"""실험 결과 정리: 실험별 3번 평균 · 흔들림 폭 · 기준 대비 % · 판정

판정 규칙
  - 기준(A1)과의 차이가 '두 실험의 흔들림 폭(3번 중 최대-최소)' 중 큰 값보다 크고, 1% 이상일 때만
    '좋아짐' 또는 '나빠짐'. 그 외는 '비슷함' (운인지 실력인지 구분할 수 없으므로)

실행: python src/summarize.py   →  outputs/experiments/summary.csv, summary.json
"""
import sys, pathlib; sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[1]))  # src/ 의 공용 모듈 사용
import json

import pandas as pd

import config as C

OUT = C.OUTPUTS / "experiments"


def main():
    df = pd.read_csv(OUT / "results.csv")
    g = df.groupby(["exp", "name", "change"], sort=False)
    s = g.agg(n=("seed", "count"), mae=("mae", "mean"), mae_min=("mae", "min"), mae_max=("mae", "max"),
              mae_big=("mae_big", "mean"), w1=("mae_w1", "mean"), w2=("mae_w2", "mean"),
              base=("base_mae", "mean"), base_big=("base_big", "mean"), epochs=("epochs", "mean"),
              sec=("sec", "mean"), params=("params", "first")).reset_index()
    s["spread"] = s["mae_max"] - s["mae_min"]
    ref = s[s.exp == "A1"].iloc[0]
    s["vs_base_pct"] = (s["mae"] - ref["mae"]) / ref["mae"] * 100
    s["vs_4w_pct"] = (s["mae"] - s["base"]) / s["base"] * 100
    s["big_vs_base_pct"] = (s["mae_big"] - ref["mae_big"]) / ref["mae_big"] * 100

    def verdict(r):
        if r.exp == "A1":
            return "기준"
        diff = r.mae - ref["mae"]
        noise = max(r.spread, ref["spread"])
        if abs(diff) > noise and abs(r.vs_base_pct) >= 1:
            return "좋아짐" if diff < 0 else "나빠짐"
        return "비슷함"
    s["verdict"] = s.apply(verdict, axis=1)
    s.to_csv(OUT / "summary.csv", index=False)
    (OUT / "summary.json").write_text(json.dumps(
        {"rows": s.round(4).to_dict(orient="records"), "four_week_mae": float(ref["base"]),
         "four_week_big": float(ref["base_big"])}, ensure_ascii=False, indent=2))
    show = s[["exp", "name", "n", "mae", "spread", "vs_base_pct", "vs_4w_pct", "mae_big", "big_vs_base_pct", "verdict", "epochs", "sec", "params"]]
    print(show.round(3).to_string(index=False))
    print(f"\n4주 평균(AI 없음) MAE {ref['base']:.3f} · 많이 팔리는 상품 {ref['base_big']:.2f}")


if __name__ == "__main__":
    main()
