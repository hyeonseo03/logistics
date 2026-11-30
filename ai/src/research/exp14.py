"""14주차: 여러 AI × 여러 조건 조합으로 최적의 AI 찾기

AI: LSTM · GRU · Attention · DLinear
조건: 보는 기간(28일 · 56일) × 키워드(브랜드 검색량) 유무  (+ DLinear는 달력 정보 유무)
  - LSTM · GRU · Attention 입력: 판매량 + 달력(요일 · 주말 · 공휴일) [+ 키워드]   ※ 가격은 지난 실험에서 방해가 되어 제외
  - DLinear: 판매량(큰 흐름 + 변화)에 키워드 · 달력 정보를 각각 직선 계산으로 더함
모든 조합: 같은 상품 2,000개 · 시드 1·2·3 · 3번 연속 검증이 안 좋아지면 멈춤
최종 선택은 '검증 기간' 점수로만 하고, 테스트 점수는 마지막에 확인만 함
실행: python src/exp14.py  →  outputs/exp14/results.csv, preds/*.npz
"""
import sys, pathlib; sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[1]))  # src/ 의 공용 모듈 사용
import copy, csv, itertools, time
import numpy as np, pandas as pd, torch
from torch import nn
import config as C
import experiment as E

OUT = C.OUTPUTS / "exp14"; (OUT / "preds").mkdir(parents=True, exist_ok=True)
H = C.OUTPUT_DAYS
torch.set_num_threads(2)

data = E.load()
prods = np.sort(np.random.default_rng(E.PRODUCT_SEED).choice(len(data["ids"]), E.N_PRODUCTS, replace=False))
dates = list(data["dates"]); t_end = dates.index(C.TRAIN_END) + 1
# 키워드: 브랜드별 하루 검색량 → 상품의 브랜드에 연결, log 후 브랜드마다 학습 기간 기준 정규화
kw = pd.read_csv(C.RAW / "brand_keyword_cnt.csv").set_index("브랜드")[dates].fillna(0)
brand = pd.read_csv(C.RAW / "train.csv", usecols=["ID", "브랜드"]).set_index("ID").loc[data["ids"], "브랜드"].values
lk = np.log1p(kw.to_numpy(np.float32)); m, s = lk[:, :t_end].mean(1, keepdims=True), lk[:, :t_end].std(1, keepdims=True); s[s < 1e-3] = 1
row = {b: i for i, b in enumerate(kw.index)}
KW = ((lk - m) / s).astype(np.float32)[[row[b] for b in brand]]
DAY = data["day_feat"]                                    # 요일 sin · cos · 주말 · 공휴일


def inputs(cal, key):
    n, t = data["scaled"].shape
    cols = [data["scaled"][..., None]]
    if cal: cols.append(np.broadcast_to(DAY[None], (n, t, 4)))
    if key: cols.append(KW[..., None])
    return np.concatenate(cols, 2).astype(np.float32)


class DLinearX(nn.Module):
    """DLinear + 추가 정보: 판매량은 큰 흐름 + 변화로 나눠 계산, 추가 정보(키워드 · 달력)는 각각 직선 계산해서 더함"""
    def __init__(self, days, n_extra):
        super().__init__()
        self.base = E.DLinear(days)
        self.extra = nn.ModuleList([nn.Linear(days, H) for _ in range(n_extra)])
        for l in self.extra: nn.init.zeros_(l.weight); nn.init.zeros_(l.bias)

    def forward(self, x):
        out = self.base(x)
        for i, l in enumerate(self.extra): out = out + l(x[:, :, i + 1])
        return out


def run(cfg, seed):
    torch.manual_seed(seed); np.random.seed(seed); rng = np.random.default_rng(seed)
    days = cfg["days"]
    X = inputs(cfg["cal"], cfg["kw"]); Y = data["scaled"]
    tr, va, te = E.train_valid_starts(data, days)
    tp, ts = np.repeat(prods, len(tr)), np.tile(tr, len(prods))
    vp, vs = np.repeat(prods, len(va)), np.tile(va, len(prods))
    net = DLinearX(days, X.shape[2] - 1) if cfg["model"] == "dlinear" else E.RNNModel(X.shape[2], cfg["model"], 64, 2)
    opt = torch.optim.Adam(net.parameters(), lr=1e-3); lf = nn.L1Loss()
    best, bs, bad, ep_run, t0 = 1e9, None, 0, 0, time.time()
    for ep in range(E.MAX_EPOCHS):
        net.train(); o = rng.permutation(len(tp)); ep_run += 1
        for i in range(0, len(o), 512):
            b = o[i:i + 512]; x, y = E.batch(X, Y, tp[b], ts[b], days)
            opt.zero_grad(); lf(net(x), y).backward(); nn.utils.clip_grad_norm_(net.parameters(), 1.0); opt.step()
        net.eval()
        with torch.no_grad():
            x, y = E.batch(X, Y, vp, vs, days); v = lf(net(x), y).item()
        if v < best - 1e-4: best, bs, bad = v, copy.deepcopy(net.state_dict()), 0
        else:
            bad += 1
            if bad >= E.PATIENCE: break
    net.load_state_dict(bs)

    def pred(starts):
        P = []
        with torch.no_grad():
            for t in starts:
                x, _ = E.batch(X, Y, prods, np.full(len(prods), t), days)
                P.append(np.clip(np.expm1(net(x).numpy() * data["std"][prods, None] + data["mean"][prods, None]), 0, None))
        return np.stack(P).astype(np.float32)
    return pred(va), pred(te), va, te, time.time() - t0, ep_run, sum(p.numel() for p in net.parameters())


def score(P, starts):
    A = np.stack([data["qty"][prods, t:t + H] for t in starts]); e = np.abs(P - A)
    return float(e.mean()), float(e[0].mean()), float(e[1].mean())


CONFIGS = []
for model, days, key in itertools.product(["lstm", "gru", "attn"], [28, 56], [False, True]):
    CONFIGS.append(dict(model=model, days=days, cal=True, kw=key))
for days, cal, key in itertools.product([28, 56], [False, True], [False, True]):
    CONFIGS.append(dict(model="dlinear", days=days, cal=cal, kw=key))
CONFIGS.sort(key=lambda c: c["model"] != "dlinear")      # 빠른 DLinear 먼저


def name(c):
    return f"{c['model']}_{c['days']}" + ("_cal" if c["cal"] else "") + ("_kw" if c["kw"] else "")


def main():
    path = OUT / "results.csv"
    done = set()
    if path.exists():
        done = {(r["name"], int(r["seed"])) for r in csv.DictReader(open(path))}
    f = open(path, "a", newline=""); w = csv.writer(f)
    if not done: w.writerow(["name", "model", "days", "cal", "kw", "seed", "val_mae", "test_mae", "test_w1", "test_w2", "sec", "epochs", "params"])
    for c in CONFIGS:
        for seed in E.SEEDS:
            n = name(c)
            if (n, seed) in done: continue
            PV, PT, va, te, sec, ep, npar = run(c, seed)
            np.savez_compressed(OUT / "preds" / f"{n}_s{seed}.npz", val=PV, test=PT)
            v = score(PV, va)[0]; t, t1, t2 = score(PT, te)
            w.writerow([n, c["model"], c["days"], int(c["cal"]), int(c["kw"]), seed, f"{v:.4f}", f"{t:.4f}", f"{t1:.4f}", f"{t2:.4f}", f"{sec:.1f}", ep, npar]); f.flush()
            print(f"{n:22s} seed{seed} val {v:.3f} test {t:.3f} ({t1:.2f}/{t2:.2f}) {sec:.0f}s", flush=True)
    print("done", flush=True)


if __name__ == "__main__":
    main()
