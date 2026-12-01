"""판매량 예측 — 최적 모델 찾기 (AWS EC2 / 내 PC 실행용 스크립트)
노트북(판매량예측_최적모델_직접찾기.ipynb)과 같은 코드. 결과는 results/ 에 저장된다.
  results/table.csv   모델별 검증 · 테스트 점수
  results/fig*.png    그래프
실행:  python run_experiments.py 2>&1 | tee results_log.txt
"""
N_PRODUCTS = 2000      # 비교에 쓸 상품 수 (전체 15,890개 중 무작위). 빠르게 해 보려면 500
SEEDS = [1, 2, 3]      # 같은 실험을 몇 번 반복할지 (시작값만 다르게)
MAX_EPOCHS = 12        # 최대 몇 바퀴 학습할지
PATIENCE = 3           # 검증 점수가 몇 번 연속 안 좋아지면 멈출지
HORIZON = 14           # 다음 며칠을 예측할지
CSV_PATH = "train.csv" # 대회 train.csv 위치 (Colab 왼쪽 폴더 아이콘으로 업로드)

import numpy as np, pandas as pd, torch, copy, time, holidays
from torch import nn
import matplotlib
matplotlib.use('Agg')
import matplotlib.pyplot as plt
import os
os.makedirs('results', exist_ok=True)
plt.rcParams["axes.unicode_minus"] = False
device = "cuda" if torch.cuda.is_available() else "cpu"
print("계산 장치:", device)

train = pd.read_csv(CSV_PATH)
META = ["ID", "제품", "대분류", "중분류", "소분류", "브랜드"]
date_cols = [c for c in train.columns if c not in META]
dates = pd.to_datetime(date_cols)
qty = train[date_cols].to_numpy(np.float32)          # (상품 수, 날짜 수) 하루 판매량
print(f"상품 {qty.shape[0]:,}개 × {qty.shape[1]}일  ({date_cols[0]} ~ {date_cols[-1]})")
print("판매가 0인 날의 비율:", round((qty == 0).mean() * 100, 1), "%")

# 상품 하나의 판매량을 그려 보면 '들쭉날쭉(잡음)'이 심하다는 걸 볼 수 있다
i = np.argsort(qty.mean(1))[-300]               # 적당히 팔리는 상품 하나
plt.figure(figsize=(12, 3)); plt.plot(dates, qty[i]); plt.title("one product - daily sales"); plt.savefig("results/fig1.png", dpi=120, bbox_inches="tight"); plt.close("all")

TRAIN_END, VAL_END, TEST_END = "2022-12-28", "2023-01-25", "2023-02-22"
idx = lambda d: date_cols.index(d)
t_end, v_end, s_end = idx(TRAIN_END) + 1, idx(VAL_END) + 1, idx(TEST_END) + 1

log_q = np.log1p(qty)
mean = log_q[:, :t_end].mean(1); std = log_q[:, :t_end].std(1); std[std < 1e-3] = 1
scaled = ((log_q - mean[:, None]) / std[:, None]).astype(np.float32)

kr = holidays.KR(years=sorted(set(dates.year)))
dow = dates.dayofweek.values
cal = np.stack([np.sin(2*np.pi*dow/7), np.cos(2*np.pi*dow/7), dow >= 5, [d in kr for d in dates]], 1).astype(np.float32)

rng = np.random.default_rng(2026)
prods = np.sort(rng.choice(len(qty), N_PRODUCTS, replace=False))   # 모든 실험에 같은 상품
print("비교에 쓰는 상품:", len(prods), "개 · 공휴일 수:", int(cal[:, 3].sum()))

def window_starts(days):
    train_s = list(range(t_end - HORIZON, days - 1, -7))[::-1]   # 정답 첫날 위치들
    val_s = [t_end, t_end + HORIZON]
    test_s = [v_end, v_end + HORIZON]
    return train_s, val_s, test_s

def make_x(use_cal):
    # 판매량(정규화) 한 칸 + (선택) 달력 4칸
    x = scaled[..., None]
    if use_cal: x = np.concatenate([x, np.broadcast_to(cal[None], (*scaled.shape, 4))], 2)
    return x.astype(np.float32)

def batch(X, p, s, days):
    i_cols = s[:, None] + np.arange(-days, 0)[None]
    o_cols = s[:, None] + np.arange(HORIZON)[None]
    return torch.from_numpy(X[p[:, None], i_cols]).to(device), torch.from_numpy(scaled[p[:, None], o_cols]).to(device)

tr, va, te = window_starts(28)
print("상품 하나당 학습 문제", len(tr), "개 →", len(tr) * len(prods), "개")

def mae(P, starts):
    A = np.stack([qty[prods, t:t + HORIZON] for t in starts])
    return float(np.abs(P - A).mean())

four = lambda starts: np.stack([np.repeat(qty[prods, t-28:t].mean(1, keepdims=True), HORIZON, 1) for t in starts])
print("4주 평균  검증 MAE", round(mae(four(va), va), 3), "| 테스트 MAE", round(mae(four(te), te), 3))

class DLinear(nn.Module):
    def __init__(self, days, kernel=7):
        super().__init__()
        self.kernel = kernel
        self.trend = nn.Linear(days, HORIZON)   # 큰 흐름 → 14일
        self.rest = nn.Linear(days, HORIZON)    # 자잘한 변화 → 14일
    def forward(self, x):
        s = x[:, :, 0]                                            # 판매량만 사용
        pad = self.kernel // 2                                    # 양 끝은 끝값으로 채워서 길이 유지
        padded = torch.cat([s[:, :1].repeat(1, pad), s, s[:, -1:].repeat(1, pad)], 1)
        trend = padded.unfold(1, self.kernel, 1).mean(-1)         # 7일 이동평균 = 큰 흐름
        return self.trend(trend) + self.rest(s - trend)           # 각각 직선 계산 후 더하기

class RNNModel(nn.Module):
    def __init__(self, n_feat, kind, hidden=64):
        super().__init__()
        self.kind = kind
        rnn = nn.GRU if kind == "gru" else nn.LSTM
        self.rnn = rnn(n_feat, hidden, num_layers=2, batch_first=True, dropout=0.1)
        out = hidden
        if kind == "attn":
            self.score = nn.Sequential(nn.Linear(hidden, hidden), nn.Tanh(), nn.Linear(hidden, 1))
            out = hidden * 2
        self.head = nn.Sequential(nn.Linear(out, hidden), nn.ReLU(), nn.Linear(hidden, HORIZON))
    def forward(self, x):
        seq, _ = self.rnn(x)                    # 날짜마다의 기억
        h = seq[:, -1]                          # 마지막 날의 기억 = 전체 요약
        if self.kind == "attn":
            w = torch.softmax(self.score(seq), 1)       # 날짜별 중요도 (합 = 1)
            h = torch.cat([h, (w * seq).sum(1)], 1)     # 요약 + 중요한 날 모음
        return x[:, -7:, 0].mean(1, keepdim=True) + self.head(h)   # 최근 7일 평균 + 변화량

for name, m in [("DLinear 28일", DLinear(28)), ("LSTM", RNNModel(5, "lstm")), ("GRU", RNNModel(5, "gru")), ("Attention", RNNModel(5, "attn"))]:
    print(f"{name:12s} 학습할 숫자 {sum(p.numel() for p in m.parameters()):>7,}개")

def run(model_name, days, use_cal, seed):
    torch.manual_seed(seed); np.random.seed(seed); r = np.random.default_rng(seed)
    X = make_x(use_cal); tr, va, te = window_starts(days)
    tp, ts = np.repeat(prods, len(tr)), np.tile(tr, len(prods))
    vp, vs = np.repeat(prods, len(va)), np.tile(va, len(prods))
    net = (DLinear(days) if model_name == "dlinear" else RNNModel(X.shape[2], model_name)).to(device)
    opt = torch.optim.Adam(net.parameters(), lr=1e-3); loss_fn = nn.L1Loss()
    best, best_state, bad, t0 = 1e9, None, 0, time.time()
    for ep in range(MAX_EPOCHS):
        net.train(); order = r.permutation(len(tp))
        for i in range(0, len(order), 512):
            b = order[i:i + 512]; x, y = batch(X, tp[b], ts[b], days)
            opt.zero_grad(); loss_fn(net(x), y).backward(); nn.utils.clip_grad_norm_(net.parameters(), 1.0); opt.step()
        net.eval()
        with torch.no_grad():
            x, y = batch(X, vp, vs, days); v = loss_fn(net(x), y).item()
        if v < best - 1e-4: best, best_state, bad = v, copy.deepcopy(net.state_dict()), 0
        else:
            bad += 1
            if bad >= PATIENCE: break
    net.load_state_dict(best_state)
    def predict(starts):
        out = []
        with torch.no_grad():
            for t in starts:
                x, _ = batch(X, prods, np.full(len(prods), t), days)
                p = net(x).cpu().numpy()
                out.append(np.clip(np.expm1(p * std[prods, None] + mean[prods, None]), 0, None))   # 원래 개수로
        return np.stack(out)
    PV, PT = predict(va), predict(te)
    return dict(val=mae(PV, va), test=mae(PT, te), sec=time.time() - t0, PV=PV, PT=PT, net=net)

def experiment(label, model_name, days, use_cal):
    rs = [run(model_name, days, use_cal, s) for s in SEEDS]
    row = dict(실험=label, 검증=np.mean([r["val"] for r in rs]), 테스트=np.mean([r["test"] for r in rs]),
               흔들림=max(r["test"] for r in rs) - min(r["test"] for r in rs), 초=np.mean([r["sec"] for r in rs]))
    print(f"{label:22s} 검증 {row['검증']:.3f} | 테스트 {row['테스트']:.3f} | 흔들림 {row['흔들림']:.3f} | {row['초']:.0f}초", flush=True)
    return row, rs

results, saved = [], {}
for label, m, d, c in [("LSTM 56일", "lstm", 56, True), ("GRU 56일", "gru", 56, True),
                       ("Attention 56일", "attn", 56, True), ("DLinear 56일", "dlinear", 56, False)]:
    row, rs = experiment(label, m, d, c); results.append(row); saved[label] = rs

row, rs = experiment("DLinear 28일", "dlinear", 28, False); results.append(row); saved["DLinear 28일"] = rs

avg = {k: (np.mean([r["PV"] for r in v], 0), np.mean([r["PT"] for r in v], 0)) for k, v in saved.items()}
for a, b in [("DLinear 28일", "Attention 56일"), ("DLinear 28일", "LSTM 56일"), ("DLinear 28일", "GRU 56일")]:
    pv, pt = (avg[a][0] + avg[b][0]) / 2, (avg[a][1] + avg[b][1]) / 2
    results.append(dict(실험=f"{a} + {b}", 검증=mae(pv, va), 테스트=mae(pt, te), 흔들림=np.nan, 초=np.nan))
    print(f"{a} + {b}: 검증 {mae(pv, va):.3f} | 테스트 {mae(pt, te):.3f}")

table = pd.DataFrame(results).sort_values("검증").reset_index(drop=True)
table.loc[len(table)] = dict(실험="(참고) 4주 평균", 검증=mae(four(va), va), 테스트=mae(four(te), te), 흔들림=np.nan, 초=np.nan)
print(table.round(3).to_string()); table.round(4).to_csv('results/table.csv', index=False, encoding='utf-8-sig')
best = table.iloc[0]
print(f"검증 1위: {best['실험']}  (검증 {best['검증']:.3f}, 테스트 {best['테스트']:.3f})")
single = table[~table.실험.str.contains(r"\+|참고")].iloc[0]
print(f"모델 하나만 쓸 때 1위: {single['실험']}  (검증 {single['검증']:.3f}, 테스트 {single['테스트']:.3f})")
t = table[table.실험 != "(참고) 4주 평균"].sort_values("테스트")
plt.figure(figsize=(8, 4)); plt.barh(t.실험, t.테스트); plt.gca().invert_yaxis(); plt.xlabel("test MAE (lower is better)"); plt.xlim(t.테스트.min() * 0.95, t.테스트.max() * 1.02); plt.savefig("results/fig2.png", dpi=120, bbox_inches="tight"); plt.close("all")

net = saved["DLinear 28일"][0]["net"].cpu()
fig, ax = plt.subplots(1, 2, figsize=(12, 4))
for a, (w, title) in zip(ax, [(net.trend.weight, "trend weights"), (net.rest.weight, "remainder weights")]):
    im = a.imshow(w.detach().numpy(), aspect="auto", cmap="RdBu_r"); a.set_title(title)
    a.set_xlabel("past day (right = yesterday)"); a.set_ylabel("future day 1..14"); plt.colorbar(im, ax=a)
plt.savefig("results/fig3.png", dpi=120, bbox_inches="tight"); plt.close("all")
w1 = net.trend.weight.detach().numpy()[0]
print("내일 예측에 가장 큰 영향을 주는 과거 날 (큰 흐름):", [f"{28 - k}일 전" for k in np.argsort(-np.abs(w1))[:3]])