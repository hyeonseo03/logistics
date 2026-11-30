"""STEP 5. 기준선 점수 재기

AI 없이 '최근 N주 평균'을 앞으로 2주 판매량으로 예측했을 때의 오차(MAE)를 계산합니다.
LSTM은 이 점수보다 낮아야 의미가 있습니다.

실행: python src/baseline.py
"""
import sys, pathlib; sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[1]))  # src/ 의 공용 모듈 사용
import json

import numpy as np

import config as C
from dataset import load, window_starts


def moving_average_forecast(qty, target_start, days):
    return np.repeat(qty[:, target_start - days:target_start].mean(axis=1, keepdims=True), C.OUTPUT_DAYS, axis=1)


def main():
    data = load()
    qty = data["qty"]
    _, val, test = window_starts(data)
    result = {}
    for name, days in [("최근 1주 평균", 7), ("최근 4주 평균", 28), ("최근 8주 평균", 56)]:
        row = {}
        for k, t in enumerate(test, 1):
            y = qty[:, t:t + C.OUTPUT_DAYS]
            row[f"test{k}"] = float(np.abs(y - moving_average_forecast(qty, t, days)).mean())
        result[name] = row
        print(f"{name}: " + "  ".join(f"{k} MAE {v:.2f}" for k, v in row.items()))
    C.OUTPUTS.mkdir(exist_ok=True)
    (C.OUTPUTS / "baseline.json").write_text(json.dumps(result, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
