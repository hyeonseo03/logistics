"""14주차 전체 상품 확인: DLinear 28일 vs DLinear 28일 + Attention 56일(달력·키워드) 앙상블
상품 15,890개 전체 · 시드 1·2·3 · 2,000개 실험과 같은 방법
실행: python src/exp14_full.py → outputs/exp14/full/results.json
"""
import sys, pathlib; sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[1]))  # src/ 의 공용 모듈 사용
import json, time
import numpy as np
import config as C
import experiment as E
import exp14 as X

X.prods = np.arange(len(X.data["ids"]))                    # 전체 상품
OUT = C.OUTPUTS / "exp14" / "full"; OUT.mkdir(parents=True, exist_ok=True)
cfgs = {"dlinear_28": dict(model="dlinear", days=28, cal=False, kw=False),
        "attn_56_cal_kw": dict(model="attn", days=56, cal=True, kw=True)}
res, preds = {}, {}
for n, c in cfgs.items():
    for seed in E.SEEDS:
        PV, PT, va, te, sec, ep, npar = X.run(c, seed)
        np.savez_compressed(OUT / f"{n}_s{seed}.npz", val=PV, test=PT)
        preds.setdefault(n, []).append((PV, PT))
        v = X.score(PV, va)[0]; t, t1, t2 = X.score(PT, te)
        res.setdefault(n, []).append(dict(seed=seed, val=v, test=t, w1=t1, w2=t2, sec=sec, epochs=ep))
        print(f"{n:16s} seed{seed} val {v:.3f} test {t:.3f} ({t1:.2f}/{t2:.2f}) {sec:.0f}s", flush=True)
        (OUT / "results.json").write_text(json.dumps(res, indent=1))
q = X.data["qty"]; P = X.prods
four = np.stack([np.repeat(q[P, t - 28:t].mean(1, keepdims=True), 14, 1) for t in te])
summary = {"4주 평균": dict(zip(["test", "w1", "w2"], X.score(four, te)))}
avg = {n: (np.mean([p[0] for p in v], 0), np.mean([p[1] for p in v], 0)) for n, v in preds.items()}
for n in avg: summary[n] = dict(val=X.score(avg[n][0], va)[0], **dict(zip(["test", "w1", "w2"], X.score(avg[n][1], te))))
ev = (avg["dlinear_28"][0] + avg["attn_56_cal_kw"][0]) / 2; et = (avg["dlinear_28"][1] + avg["attn_56_cal_kw"][1]) / 2
summary["앙상블"] = dict(val=X.score(ev, va)[0], **dict(zip(["test", "w1", "w2"], X.score(et, te))))
res["summary"] = summary
(OUT / "results.json").write_text(json.dumps(res, ensure_ascii=False, indent=1))
print(json.dumps(summary, ensure_ascii=False, indent=1)); print("done", flush=True)
