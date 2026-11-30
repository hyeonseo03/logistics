"""14주차 결과 정리: 조합별 평균 · 흔들림, 검증 점수로 고른 1위, 두 AI 평균(앙상블)
실행: python src/analyze14.py → outputs/exp14/summary.json
"""
import sys, pathlib; sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[1]))  # src/ 의 공용 모듈 사용
import itertools, json
import numpy as np, pandas as pd
import config as C
import experiment as E

OUT = C.OUTPUTS / "exp14"
data = E.load()
prods = np.sort(np.random.default_rng(E.PRODUCT_SEED).choice(len(data["ids"]), E.N_PRODUCTS, replace=False))
_, va, te = E.train_valid_starts(data, 28)
A_val = np.stack([data["qty"][prods, t:t + 14] for t in va]); A_te = np.stack([data["qty"][prods, t:t + 14] for t in te])
mae = lambda P, A: float(np.abs(P - A).mean())

r = pd.read_csv(OUT / "results.csv")
g = r.groupby(["name", "model", "days", "cal", "kw"], sort=False).agg(
    n=("seed", "count"), val=("val_mae", "mean"), test=("test_mae", "mean"), tmin=("test_mae", "min"), tmax=("test_mae", "max"),
    w1=("test_w1", "mean"), w2=("test_w2", "mean"), sec=("sec", "mean"), params=("params", "first")).reset_index()
g["spread"] = g.tmax - g.tmin
g = g.sort_values("val").reset_index(drop=True)

# 앙상블: 각 조합의 3개 시드 예측 평균 → 두 조합 평균
P = {}
for n in g.name:
    v = [np.load(OUT / "preds" / f"{n}_s{s}.npz") for s in E.SEEDS]
    P[n] = (np.mean([x["val"] for x in v], 0), np.mean([x["test"] for x in v], 0))
ens = []
for a, b in itertools.combinations(g.name, 2):
    if a.split("_")[0] == b.split("_")[0]: continue          # 서로 다른 AI끼리만
    pv, pt = (P[a][0] + P[b][0]) / 2, (P[a][1] + P[b][1]) / 2
    ens.append(dict(name=f"{a} + {b}", val=mae(pv, A_val), test=mae(pt, A_te), w1=mae(pt[0], A_te[0]), w2=mae(pt[1], A_te[1])))
ens = pd.DataFrame(ens).sort_values("val").reset_index(drop=True)
seedavg = pd.DataFrame([dict(name=n, val=mae(P[n][0], A_val), test=mae(P[n][1], A_te)) for n in g.name]).sort_values("val")
four = float(np.abs(np.stack([np.repeat(data["qty"][prods, t - 28:t].mean(1, keepdims=True), 14, 1) for t in te]) - A_te).mean())
four_val = float(np.abs(np.stack([np.repeat(data["qty"][prods, t - 28:t].mean(1, keepdims=True), 14, 1) for t in va]) - A_val).mean())

pd.set_option("display.width", 200)
print(g[["name", "n", "val", "test", "spread", "w1", "w2", "sec", "params"]].round(3).to_string())
print("\n앙상블 상위 8 (검증 기준)\n", ens.head(8).round(3).to_string())
print("\n4주 평균 val", round(four_val, 3), "test", round(four, 3))
(OUT / "summary.json").write_text(json.dumps({"single": g.round(4).to_dict("records"), "ens": ens.head(15).round(4).to_dict("records"),
    "seedavg": seedavg.round(4).to_dict("records"), "four_test": four, "four_val": four_val}, ensure_ascii=False, indent=1))
