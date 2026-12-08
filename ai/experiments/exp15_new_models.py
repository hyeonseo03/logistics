"""15주차: DLinear 이후 나온 시계열 모델과 비교
같은 조건: 상품 2,000개(seed 2026) · 학습 ~2022-12-28 · 검증 ~2023-01-25 · 테스트 ~2023-02-22
           시작값 3개(1,2,3) · 검증 MAE로 선택 · 테스트 MAE는 확인용
사용법: python exp15.py CONFIG [CONFIG ...]   (이미 끝난 설정은 건너뜀)
결과:   out/runs.csv, out/preds/<config>.npz (검증·테스트 예측, 시드 평균 전)
"""
import sys, os, copy, time, csv, json
import numpy as np, pandas as pd, torch, holidays
from torch import nn

torch.set_num_threads(2)
HERE = os.path.dirname(os.path.abspath(__file__))
DATA = os.environ.get("TRAIN_CSV", os.path.join(HERE, "..", "data", "raw", "train.csv"))
FULL = os.environ.get("FULL") == "1"          # FULL=1 이면 전체 15,890개 상품
OUT = os.path.join(HERE, "out_full" if FULL else "out"); os.makedirs(os.path.join(OUT, "preds"), exist_ok=True)
N_PRODUCTS, SEEDS, MAX_EPOCHS, PATIENCE, H = 2000, [1, 2, 3], 12, 3, 14
if FULL: SEEDS = [int(x) for x in os.environ.get("SEEDS", "1").split(",")]

train = pd.read_csv(DATA)
META = ["ID", "제품", "대분류", "중분류", "소분류", "브랜드"]
date_cols = [c for c in train.columns if c not in META]
dates = pd.to_datetime(date_cols)
qty = train[date_cols].to_numpy(np.float32)
t_end = date_cols.index("2022-12-28") + 1
v_end = date_cols.index("2023-01-25") + 1
log_q = np.log1p(qty)
mean = log_q[:, :t_end].mean(1); std = log_q[:, :t_end].std(1); std[std < 1e-3] = 1
scaled = ((log_q - mean[:, None]) / std[:, None]).astype(np.float32)
kr = holidays.KR(years=sorted(set(dates.year)))
dow = dates.dayofweek.values
cal = np.stack([np.sin(2 * np.pi * dow / 7), np.cos(2 * np.pi * dow / 7), dow >= 5, [d in kr for d in dates]], 1).astype(np.float32)
prods = np.arange(len(qty)) if FULL else np.sort(np.random.default_rng(2026).choice(len(qty), N_PRODUCTS, replace=False))


def starts(days):
    return list(range(t_end - H, days - 1, -7))[::-1], [t_end, t_end + H], [v_end, v_end + H]


def make_x(use_cal):
    x = scaled[..., None]
    if use_cal:
        x = np.concatenate([x, np.broadcast_to(cal[None], (*scaled.shape, 4))], 2)
    return np.ascontiguousarray(x, dtype=np.float32)


def batch(X, p, s, days):
    ic = s[:, None] + np.arange(-days, 0)[None]
    oc = s[:, None] + np.arange(H)[None]
    return torch.from_numpy(X[p[:, None], ic]), torch.from_numpy(scaled[p[:, None], oc])


def back(z):  # 정규화 되돌리기 → 실제 개수
    return np.clip(np.expm1(z * std[prods, None] + mean[prods, None]), 0, None)


def mae(P, st):
    A = np.stack([qty[prods, t:t + H] for t in st])
    return float(np.abs(P - A).mean())


# ------------------------------------------------------------------ 모델
class DLinear(nn.Module):
    def __init__(self, L, k=7):
        super().__init__(); self.k = k
        self.trend, self.rest = nn.Linear(L, H), nn.Linear(L, H)
    def forward(self, x):
        s = x[:, :, 0]; p = self.k // 2
        pad = torch.cat([s[:, :1].repeat(1, p), s, s[:, -1:].repeat(1, p)], 1)
        tr = pad.unfold(1, self.k, 1).mean(-1)
        return self.trend(tr) + self.rest(s - tr)


class NLinear(nn.Module):  # DLinear 논문의 다른 단순 모델: 마지막 값을 빼고 직선 계산
    def __init__(self, L):
        super().__init__(); self.lin = nn.Linear(L, H)
    def forward(self, x):
        s = x[:, :, 0]; last = s[:, -1:]
        return self.lin(s - last) + last


class RNNModel(nn.Module):
    def __init__(self, n_feat, kind, hidden=64):
        super().__init__(); self.kind = kind
        rnn = nn.GRU if kind == "gru" else nn.LSTM
        self.rnn = rnn(n_feat, hidden, num_layers=2, batch_first=True, dropout=0.1)
        out = hidden
        if kind == "attn":
            self.score = nn.Sequential(nn.Linear(hidden, hidden), nn.Tanh(), nn.Linear(hidden, 1)); out = hidden * 2
        self.head = nn.Sequential(nn.Linear(out, hidden), nn.ReLU(), nn.Linear(hidden, H))
    def forward(self, x):
        seq, _ = self.rnn(x); h = seq[:, -1]
        if self.kind == "attn":
            w = torch.softmax(self.score(seq), 1); h = torch.cat([h, (w * seq).sum(1)], 1)
        return x[:, -7:, 0].mean(1, keepdim=True) + self.head(h)


class PatchTST(nn.Module):
    """2023 · 판매량을 7일씩 묶은 조각(패치)을 단어처럼 Transformer에 넣는다 (상품별 독립)."""
    def __init__(self, L, patch=7, d=64, heads=4, layers=2):
        super().__init__(); self.patch = patch; n = L // patch
        self.emb = nn.Linear(patch, d)
        self.pos = nn.Parameter(torch.randn(1, n, d) * 0.02)
        layer = nn.TransformerEncoderLayer(d, heads, dim_feedforward=128, dropout=0.1, batch_first=True)
        self.enc = nn.TransformerEncoder(layer, layers)
        self.head = nn.Sequential(nn.Flatten(), nn.Dropout(0.1), nn.Linear(n * d, H))
    def forward(self, x):
        s = x[:, :, 0]; lvl = s[:, -7:].mean(1, keepdim=True)
        z = (s - lvl).unfold(1, self.patch, self.patch)        # (B, 조각 수, 7)
        return self.head(self.enc(self.emb(z) + self.pos)) + lvl


class TSMixer(nn.Module):
    """2023 · 시간 방향 MLP와 변수 방향 MLP를 번갈아 섞는다 (판매량 + 달력)."""
    def __init__(self, L, C, ff=64, blocks=2, drop=0.1):
        super().__init__()
        self.tn = nn.ModuleList([nn.LayerNorm(C) for _ in range(blocks)])
        self.tm = nn.ModuleList([nn.Sequential(nn.Linear(L, L), nn.ReLU(), nn.Dropout(drop)) for _ in range(blocks)])
        self.fn = nn.ModuleList([nn.LayerNorm(C) for _ in range(blocks)])
        self.fm = nn.ModuleList([nn.Sequential(nn.Linear(C, ff), nn.ReLU(), nn.Dropout(drop), nn.Linear(ff, C)) for _ in range(blocks)])
        self.proj = nn.Linear(L, H)
    def forward(self, x):
        lvl = x[:, -7:, 0].mean(1, keepdim=True)
        z = torch.cat([x[:, :, :1] - lvl[:, :, None], x[:, :, 1:]], 2)
        for tn, tm, fn, fm in zip(self.tn, self.tm, self.fn, self.fm):
            z = z + tm(tn(z).transpose(1, 2)).transpose(1, 2)
            z = z + fm(fn(z))
        return self.proj(z.transpose(1, 2))[:, 0] + lvl


class ITransformer(nn.Module):
    """2024 · 변수(판매량, 요일, 주말, 공휴일) 하나를 통째로 한 단어로 보고 변수끼리 Attention."""
    def __init__(self, L, d=64, heads=4, layers=2):
        super().__init__()
        self.emb = nn.Linear(L, d)
        layer = nn.TransformerEncoderLayer(d, heads, dim_feedforward=128, dropout=0.1, batch_first=True)
        self.enc = nn.TransformerEncoder(layer, layers)
        self.head = nn.Linear(d, H)
    def forward(self, x):
        lvl = x[:, -7:, 0].mean(1, keepdim=True)
        z = torch.cat([x[:, :, :1] - lvl[:, :, None], x[:, :, 1:]], 2).transpose(1, 2)   # (B, 변수, 날짜)
        return self.head(self.enc(self.emb(z)))[:, 0] + lvl


CONFIGS = {
    "dlinear_28":   dict(kind="dlinear", days=28, cal=False),
    "nlinear_28":   dict(kind="nlinear", days=28, cal=False),
    "attn_56_cal":  dict(kind="attn", days=56, cal=True),
    "lstm_56_cal":  dict(kind="lstm", days=56, cal=True),
    "patchtst_28":  dict(kind="patchtst", days=28, cal=False),
    "patchtst_56":  dict(kind="patchtst", days=56, cal=False),
    "tsmixer_56_cal": dict(kind="tsmixer", days=56, cal=True),
    "itrans_56_cal": dict(kind="itrans", days=56, cal=True),
    "lgbm_28_cal":  dict(kind="lgbm", days=28, cal=True),
}


def build(cfg, C):
    k, L = cfg["kind"], cfg["days"]
    if k == "dlinear": return DLinear(L)
    if k == "nlinear": return NLinear(L)
    if k == "patchtst": return PatchTST(L)
    if k == "tsmixer": return TSMixer(L, C)
    if k == "itrans": return ITransformer(L)
    return RNNModel(C, k)


def run_torch(cfg, seed):
    torch.manual_seed(seed); np.random.seed(seed); r = np.random.default_rng(seed)
    X = make_x(cfg["cal"]); L = cfg["days"]; tr, va, te = starts(L)
    tp, ts = np.repeat(prods, len(tr)), np.tile(tr, len(prods))
    vp, vs = np.repeat(prods, len(va)), np.tile(va, len(prods))
    net = build(cfg, X.shape[2])
    opt = torch.optim.Adam(net.parameters(), lr=1e-3); lf = nn.L1Loss()
    best, bs, bad, ep_used = 1e9, None, 0, 0
    for ep in range(MAX_EPOCHS):
        net.train(); order = r.permutation(len(tp))
        for i in range(0, len(order), 512):
            b = order[i:i + 512]; x, y = batch(X, tp[b], ts[b], L)
            opt.zero_grad(); lf(net(x), y).backward(); nn.utils.clip_grad_norm_(net.parameters(), 1.0); opt.step()
        net.eval()
        with torch.no_grad():
            x, y = batch(X, vp, vs, L); v = lf(net(x), y).item()
        ep_used = ep + 1
        if v < best - 1e-4: best, bs, bad = v, copy.deepcopy(net.state_dict()), 0
        else:
            bad += 1
            if bad >= PATIENCE: break
    net.load_state_dict(bs); net.eval()
    def pred(st):
        with torch.no_grad():
            return np.stack([back(net(batch(X, prods, np.full(len(prods), t), L)[0]).numpy()) for t in st])
    return pred(va), pred(te), sum(p.numel() for p in net.parameters()), ep_used


# ------------------------------------------------------------------ LightGBM (트리 모델, M5 대회 방식)
def lgbm_rows(st, L):
    """창 하나(상품 × 시작점)를 14줄(예측할 날 h=0..13)로 펼쳐 특징을 만든다."""
    P = np.repeat(prods, len(st)); S = np.tile(st, len(prods))
    ic = S[:, None] + np.arange(-L, 0)[None]
    win = scaled[P[:, None], ic]                                  # (창, L)
    raw = qty[P[:, None], ic]
    lvl = win[:, -7:].mean(1, keepdims=True)
    base = np.concatenate([win - lvl, lvl,
                           win[:, -14:].mean(1, keepdims=True) - lvl, win.mean(1, keepdims=True) - lvl,
                           win.std(1, keepdims=True), (raw == 0).mean(1, keepdims=True),
                           mean[P][:, None], std[P][:, None]], 1)
    rows, ys, keys = [], [], []
    for h in range(H):
        c = cal[S + h]
        rows.append(np.concatenate([base, np.full((len(S), 1), h, np.float32), c], 1))
        ys.append(scaled[P, S + h] - lvl[:, 0]); keys.append(lvl[:, 0])
    return np.vstack(rows).astype(np.float32), np.concatenate(ys), np.concatenate(keys), len(S)


def run_lgbm(cfg, seed):
    import lightgbm as lgb
    L = cfg["days"]; tr, va, te = starts(L)
    Xtr, ytr, _, _ = lgbm_rows(tr, L)
    Xva, yva, lva, nva = lgbm_rows(va, L)
    Xte, _, lte, nte = lgbm_rows(te, L)
    params = dict(objective="l1", learning_rate=0.05, num_leaves=63, min_data_in_leaf=200,
                  feature_fraction=0.8, bagging_fraction=0.8, bagging_freq=1, seed=seed, verbose=-1, num_threads=2)
    m = lgb.train(params, lgb.Dataset(Xtr, ytr), 1500, valid_sets=[lgb.Dataset(Xva, yva)],
                  callbacks=[lgb.early_stopping(50, verbose=False)])
    def pred(Xs, lv, n, st):
        z = (m.predict(Xs, num_iteration=m.best_iteration) + lv).reshape(H, n).T     # (창, 14)
        z = z.reshape(len(prods), len(st), H).transpose(1, 0, 2)                       # (시작점, 상품, 14)
        return np.stack([back(z[i]) for i in range(len(st))])
    return pred(Xva, lva, nva, va), pred(Xte, lte, nte, te), m.num_trees(), m.best_iteration


def main(names):
    runs = os.path.join(OUT, "runs.csv")
    done = set()
    if os.path.exists(runs):
        done = {(r["config"], int(r["seed"])) for r in csv.DictReader(open(runs))}
    for name in names:
        cfg = CONFIGS[name]
        for seed in SEEDS:
            if (name, seed) in done: continue
            t0 = time.time()
            pv, pt, npar, ep = (run_lgbm if cfg["kind"] == "lgbm" else run_torch)(cfg, seed)
            sec = time.time() - t0
            _, va, te = starts(cfg["days"])
            np.savez_compressed(os.path.join(OUT, "preds", f"{name}_s{seed}.npz"), val=pv, test=pt)
            row = dict(config=name, seed=seed, val=round(mae(pv, va), 4), test=round(mae(pt, te), 4),
                       params=npar, epochs=ep, sec=round(sec, 1))
            new = not os.path.exists(runs)
            with open(runs, "a", newline="") as f:
                w = csv.DictWriter(f, fieldnames=list(row)); new and w.writeheader(); w.writerow(row)
            print(row, flush=True)


if __name__ == "__main__":
    if sys.argv[1:] == ["base"]:
        _, va, te = starts(28)
        four = lambda st: np.stack([np.repeat(qty[prods, t - 28:t].mean(1, keepdims=True), H, 1) for t in st])
        print("4주 평균", round(mae(four(va), va), 3), round(mae(four(te), te), 3))
    else:
        main(sys.argv[1:])
