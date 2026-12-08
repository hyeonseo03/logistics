"""15주차 결과 정리: 설정별 평균·편차, 앙상블(두 모델 예측 평균), 1% 판단 기준"""
import os, json, itertools
import numpy as np, pandas as pd
import exp15_new_models as E

OUT = E.OUT
runs = pd.read_csv(os.path.join(OUT, "runs.csv"))
_, VA, TE = E.starts(28)
single = (runs.groupby("config")
          .agg(val=("val", "mean"), test=("test", "mean"), vmin=("val", "min"), vmax=("val", "max"),
               tmin=("test", "min"), tmax=("test", "max"), params=("params", "first"), sec=("sec", "mean"), n=("seed", "count"))
          .reset_index())
single["val_spread"] = single.vmax - single.vmin
single["test_spread"] = single.tmax - single.tmin
single = single.sort_values("val")

preds = {}
for c in single.config:
    fs = [os.path.join(OUT, "preds", f"{c}_s{s}.npz") for s in E.SEEDS]
    if all(os.path.exists(f) for f in fs):
        d = [np.load(f) for f in fs]
        preds[c] = (np.mean([x["val"] for x in d], 0), np.mean([x["test"] for x in d], 0))

ens = []
for a, b in itertools.combinations(preds, 2):
    pv = (preds[a][0] + preds[b][0]) / 2; pt = (preds[a][1] + preds[b][1]) / 2
    ens.append(dict(config=f"{a} + {b}", val=E.mae(pv, VA), test=E.mae(pt, TE)))
ens = pd.DataFrame(ens).sort_values("val") if ens else pd.DataFrame()

four = lambda st: np.stack([np.repeat(E.qty[E.prods, t - 28:t].mean(1, keepdims=True), E.H, 1) for t in st])
base = dict(val=E.mae(four(VA), VA), test=E.mae(four(TE), TE))

# 설 직후 2주(테스트 첫 창) / 평소 2주(두 번째 창)
def split_test(pt):
    A = [E.qty[E.prods, t:t + E.H] for t in TE]
    return [float(np.abs(pt[i] - A[i]).mean()) for i in range(2)]
weeks = {c: split_test(p[1]) for c, p in preds.items()}

pd.set_option("display.width", 200)
print("4주 평균", base)
print(single[["config", "val", "test", "val_spread", "test_spread", "params", "sec", "n"]].round(4).to_string(index=False))
print(ens.head(12).round(4).to_string(index=False))
print({k: [round(x, 3) for x in v] for k, v in weeks.items()})
json.dump(dict(base=base, single=single.round(4).to_dict("records"), ens=ens.round(4).to_dict("records"),
               weeks=weeks), open(os.path.join(OUT, "summary.json"), "w"), ensure_ascii=False, indent=1)
