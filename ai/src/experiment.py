"""12주차: 공정한 비교 실험

원칙
  1) 기준(BASE) 설정을 하나 정한다.
  2) 실험마다 기준에서 '딱 한 가지'만 바꾼다.
  3) 모든 실험은 같은 상품 2,000개 · 같은 날짜(학습/검증/테스트) · 같은 시드 3개로 돌린다.
  4) 테스트 기간(2023-01-26 ~ 02-22) MAE로 비교하고, 3번 평균과 흔들림 폭을 함께 본다.

실행
  python src/experiment.py --list            실험 목록 보기
  python src/experiment.py --only A1 --seeds 1   한 실험만 빠르게
  python src/experiment.py                   전체 실행 (이미 끝난 실험은 건너뜀)
결과
  outputs/experiments/results.csv
"""
import argparse
import copy
import csv
import time

import numpy as np
import pandas as pd
import torch
from torch import nn

import config as C
from dataset import load, window_starts

OUT_DIR = C.OUTPUTS / "experiments"
RESULTS = OUT_DIR / "results.csv"
N_PRODUCTS = 2000          # 빠른 비교를 위해 상품 2,000개만 (모든 실험이 같은 상품)
PRODUCT_SEED = 2026
SEEDS = [1, 2, 3]
MAX_EPOCHS = 12
PATIENCE = 3

# ------------------------------------------------------------------ 기준 설정
BASE = dict(
    model="lstm",          # lstm | gru | bilstm | attn | dlinear
    input_days=56,         # 몇 일을 보고
    features=["price", "dow", "weekend", "holiday"],   # 판매량은 항상 포함
    loss="mae",            # mae | mse
    hidden=64,
    layers=2,
)

# ------------------------------------------------------------------ 실험 목록 (기준에서 한 가지씩만 변경)
EXPERIMENTS = [
    ("A1", "기준 (LSTM)", "-", {}),
    ("A2", "GRU", "모델: LSTM → GRU", {"model": "gru"}),
    ("A3", "양방향 LSTM", "모델: LSTM → 양방향 LSTM", {"model": "bilstm"}),
    ("A4", "LSTM + Attention", "모델: LSTM에 Attention 추가", {"model": "attn"}),
    ("A5", "DLinear", "모델: LSTM → DLinear", {"model": "dlinear"}),
    ("B1", "7일 보기", "기간: 56일 → 7일", {"input_days": 7}),
    ("B2", "28일 보기", "기간: 56일 → 28일", {"input_days": 28}),
    ("B3", "90일 보기", "기간: 56일 → 90일", {"input_days": 90}),
    ("C1", "판매량만", "힌트: 전부 빼기", {"features": []}),
    ("C2", "요일·주말 빼기", "힌트: 요일 · 주말 빼기", {"features": ["price", "holiday"]}),
    ("C3", "공휴일 빼기", "힌트: 공휴일 빼기", {"features": ["price", "dow", "weekend"]}),
    ("C4", "가격 빼기", "힌트: 가격 빼기", {"features": ["dow", "weekend", "holiday"]}),
    ("C5", "월급날 추가", "힌트: 월급날 추가", {"features": ["price", "dow", "weekend", "holiday", "salary"]}),
    ("D1", "MSE 손실", "학습: 손실 MAE → MSE", {"loss": "mse"}),
    ("D2", "128칸", "학습: 기억 64칸 → 128칸", {"hidden": 128}),
    # 추가 확인: A5(DLinear)를 새 기준으로 놓고 기간만 바꾸기
    ("E1", "DLinear + 28일", "A5에서 기간: 56일 → 28일", {"model": "dlinear", "input_days": 28}),
    ("E2", "DLinear + 90일", "A5에서 기간: 56일 → 90일", {"model": "dlinear", "input_days": 90}),
]


# ------------------------------------------------------------------ 입력 만들기
def build_inputs(data, features):
    """판매량 + 선택한 힌트들을 (상품, 날짜, 특징) 배열로 쌓는다."""
    n, t = data["scaled"].shape
    day = data["day_feat"]                              # (날짜, 4): sin, cos, 주말, 공휴일
    dates = pd.to_datetime(data["dates"])
    salary = np.isin(dates.day, [8, 9, 10, 23, 24, 25]).astype(np.float32)   # '일' 자리로만 판단
    per_day = {"dow": day[:, 0:2], "weekend": day[:, 2:3], "holiday": day[:, 3:4], "salary": salary[:, None]}
    cols = [data["scaled"][..., None]]
    if "price" in features:
        cols.append(data["price_feat"][..., None])
    for name in ["dow", "weekend", "holiday", "salary"]:
        if name in features:
            cols.append(np.broadcast_to(per_day[name][None], (n, t, per_day[name].shape[1])))
    return np.concatenate(cols, axis=2).astype(np.float32)


def batch(X, Y, prod, start, days, horizon=C.OUTPUT_DAYS):
    in_cols = start[:, None] + np.arange(-days, 0)[None]
    out_cols = start[:, None] + np.arange(horizon)[None]
    p = prod[:, None]
    return torch.from_numpy(X[p, in_cols]), torch.from_numpy(Y[p, out_cols])


# ------------------------------------------------------------------ 모델
class RNNModel(nn.Module):
    """LSTM · GRU · 양방향 LSTM · LSTM+Attention 공통 틀. 최근 7일 평균 + 변화량을 예측."""
    def __init__(self, n_feat, kind, hidden, layers, horizon=C.OUTPUT_DAYS):
        super().__init__()
        self.kind = kind
        rnn = nn.GRU if kind == "gru" else nn.LSTM
        self.rnn = rnn(n_feat, hidden, num_layers=layers, batch_first=True, dropout=0.1,
                       bidirectional=(kind == "bilstm"))
        out = hidden * (2 if kind == "bilstm" else 1)
        if kind == "attn":
            self.score = nn.Sequential(nn.Linear(hidden, hidden), nn.Tanh(), nn.Linear(hidden, 1))
            out = hidden * 2
        self.head = nn.Sequential(nn.Linear(out, hidden), nn.ReLU(), nn.Linear(hidden, horizon))

    def forward(self, x):
        seq, _ = self.rnn(x)                                  # (B, 날짜, hidden)
        h = seq[:, -1]
        if self.kind == "attn":
            w = torch.softmax(self.score(seq), dim=1)         # 날짜별 중요도 (합 = 1)
            h = torch.cat([h, (w * seq).sum(1)], dim=1)
        return x[:, -7:, 0].mean(1, keepdim=True) + self.head(h)


class DLinear(nn.Module):
    """판매량을 큰 흐름(7일 이동평균)과 나머지로 나눠 각각 직선 계산 후 더함. 판매량만 사용."""
    def __init__(self, days, horizon=C.OUTPUT_DAYS, kernel=7):
        super().__init__()
        self.kernel = kernel
        self.trend = nn.Linear(days, horizon)
        self.rest = nn.Linear(days, horizon)

    def forward(self, x):
        s = x[:, :, 0]                                        # (B, 날짜) 판매량만
        pad = self.kernel // 2
        padded = torch.cat([s[:, :1].repeat(1, pad), s, s[:, -1:].repeat(1, pad)], dim=1)
        trend = padded.unfold(1, self.kernel, 1).mean(-1)     # 이동평균 = 큰 흐름
        return self.trend(trend) + self.rest(s - trend)


class PatchTST(nn.Module):
    """2023 · 판매량을 7일씩 묶은 조각(패치)을 단어처럼 Transformer에 넣는다. 판매량만 사용, 상품마다 따로 계산.
    최근 7일 평균을 기준값으로 빼고 예측한 뒤 다시 더한다 (다른 모델과 같은 '수준 + 변화량' 방식)."""
    def __init__(self, days, horizon=C.OUTPUT_DAYS, patch=7, d=64, heads=4, layers=2):
        super().__init__()
        self.patch = patch
        n = days // patch                                     # 56일 → 8조각
        self.emb = nn.Linear(patch, d)                        # 조각 하나(7일) → 64차원
        self.pos = nn.Parameter(torch.randn(1, n, d) * 0.02)  # 몇 번째 조각인지 위치 정보
        layer = nn.TransformerEncoderLayer(d, heads, dim_feedforward=128, dropout=0.1, batch_first=True)
        self.enc = nn.TransformerEncoder(layer, layers)       # 조각끼리 Attention
        self.head = nn.Sequential(nn.Flatten(), nn.Dropout(0.1), nn.Linear(n * d, horizon))

    def forward(self, x):
        s = x[:, :, 0]                                        # (B, 날짜) 판매량만
        lvl = s[:, -7:].mean(1, keepdim=True)                 # 기준값 = 최근 7일 평균
        z = (s - lvl).unfold(1, self.patch, self.patch)       # (B, 8, 7)
        return self.head(self.enc(self.emb(z) + self.pos)) + lvl


def make_model(cfg, n_feat):
    if cfg["model"] == "dlinear":
        return DLinear(cfg["input_days"])
    if cfg["model"] == "patchtst":
        return PatchTST(cfg["input_days"])
    return RNNModel(n_feat, cfg["model"], cfg["hidden"], cfg["layers"])


# ------------------------------------------------------------------ 학습 · 평가
def train_valid_starts(data, days):
    _, val, test = window_starts(data)
    t_end = int(np.where(data["dates"] == C.TRAIN_END)[0][0]) + 1
    last = t_end - C.OUTPUT_DAYS
    train = list(range(last, days - 1, -C.STRIDE))[::-1]     # 정답이 학습 기간 안에서 끝나는 창, 7일 간격
    return train, val, test


def run_one(data, prods, cfg, seed):
    torch.manual_seed(seed)
    np.random.seed(seed)
    rng = np.random.default_rng(seed)
    X = build_inputs(data, cfg["features"])
    Y = data["scaled"]
    days = cfg["input_days"]
    tr, va, te = train_valid_starts(data, days)
    tp, ts = np.repeat(prods, len(tr)), np.tile(tr, len(prods))
    vp, vs = np.repeat(prods, len(va)), np.tile(va, len(prods))

    model = make_model(cfg, X.shape[2])
    opt = torch.optim.Adam(model.parameters(), lr=1e-3)
    loss_fn = nn.L1Loss() if cfg["loss"] == "mae" else nn.MSELoss()
    val_fn = nn.L1Loss()                                       # 검증은 모든 실험이 같은 기준(MAE)

    best, best_state, bad, epochs = float("inf"), None, 0, 0
    t0 = time.time()
    for ep in range(MAX_EPOCHS):
        model.train()
        order = rng.permutation(len(tp))
        for i in range(0, len(order), 512):
            b = order[i:i + 512]
            x, y = batch(X, Y, tp[b], ts[b], days)
            opt.zero_grad()
            loss_fn(model(x), y).backward()
            nn.utils.clip_grad_norm_(model.parameters(), 1.0)
            opt.step()
        model.eval()
        with torch.no_grad():
            x, y = batch(X, Y, vp, vs, days)
            v = val_fn(model(x), y).item()
        epochs = ep + 1
        if v < best - 1e-4:
            best, best_state, bad = v, copy.deepcopy(model.state_dict()), 0   # 진짜 복사본으로 저장
        else:
            bad += 1
            if bad >= PATIENCE:
                break
    model.load_state_dict(best_state)

    # 테스트: 원래 개수로 되돌려 MAE 계산
    qty, mean, std = data["qty"], data["mean"], data["std"]
    errs, base_errs = [], []
    with torch.no_grad():
        for t in te:
            x, _ = batch(X, Y, prods, np.full(len(prods), t), days)
            pred = np.clip(np.expm1(model(x).numpy() * std[prods, None] + mean[prods, None]), 0, None)
            real = qty[prods, t:t + C.OUTPUT_DAYS]
            errs.append(np.abs(pred - real))
            base_errs.append(np.abs(qty[prods, t - 28:t].mean(1, keepdims=True) - real))
    E, BE = np.hstack(errs), np.hstack(base_errs)
    level = qty[prods, te[0] - 56:te[0]].mean(1)
    big = level >= 10
    return dict(val_loss=best, mae=E.mean(), mae_w1=errs[0].mean(), mae_w2=errs[1].mean(),
                mae_big=E[big].mean(), base_mae=BE.mean(), base_big=BE[big].mean(),
                epochs=epochs, sec=time.time() - t0,
                params=sum(p.numel() for p in model.parameters()))


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--only", nargs="*")
    ap.add_argument("--seeds", type=int, nargs="*", default=SEEDS)
    ap.add_argument("--list", action="store_true")
    args = ap.parse_args()
    if args.list:
        for e in EXPERIMENTS:
            print(e[0], e[1], "|", e[2])
        return

    OUT_DIR.mkdir(parents=True, exist_ok=True)
    data = load()
    prods = np.sort(np.random.default_rng(PRODUCT_SEED).choice(len(data["ids"]), N_PRODUCTS, replace=False))
    done = set()
    if RESULTS.exists():
        done = {(r["exp"], int(r["seed"])) for r in csv.DictReader(open(RESULTS))}
    fields = ["exp", "name", "change", "seed", "val_loss", "mae", "mae_w1", "mae_w2", "mae_big",
              "base_mae", "base_big", "epochs", "sec", "params"]
    new_file = not RESULTS.exists()
    with open(RESULTS, "a", newline="") as f:
        w = csv.DictWriter(f, fieldnames=fields)
        if new_file:
            w.writeheader()
        for seed in args.seeds:                       # 시드 1로 전부 → 시드 2로 전부 → …
            for code, name, change, diff in EXPERIMENTS:
                if args.only and code not in args.only:
                    continue
                if (code, seed) in done:
                    continue
                cfg = {**BASE, **diff}
                r = run_one(data, prods, cfg, seed)
                row = dict(exp=code, name=name, change=change, seed=seed,
                           **{k: (round(float(v), 5) if isinstance(v, (float, np.floating)) else v) for k, v in r.items()})
                w.writerow(row)
                f.flush()
                print(f"[{code} seed{seed}] {name:16s} MAE {r['mae']:.3f} (4주평균 {r['base_mae']:.3f}) "
                      f"big {r['mae_big']:.2f} val {r['val_loss']:.4f} ep {r['epochs']} {r['sec']:.0f}s", flush=True)


if __name__ == "__main__":
    main()
