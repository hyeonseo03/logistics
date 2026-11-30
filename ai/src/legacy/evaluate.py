"""STEP 7. 평가

테스트 기간(2023-01-26 ~ 02-22)을 2주씩 두 번 예측해 실제 판매량과 비교합니다.
  - 전체 MAE: LSTM vs 최근 4주 평균
  - 대분류별 MAE, 판매량 구간별 MAE
  - LSTM이 기준선보다 잘 맞힌 상품 비율
  - 예시 상품 그래프, 학습 곡선 그래프

실행: python src/evaluate.py
결과: outputs/results.json, outputs/*.png
"""
import sys, pathlib; sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[1]))  # src/ 의 공용 모듈 사용
import json

import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt
import numpy as np
import pandas as pd
import torch

import config as C
from dataset import inverse, load, make_batch, window_starts
from model import load_model

from matplotlib import font_manager
_installed = {f.name for f in font_manager.fontManager.ttflist}
plt.rcParams["font.family"] = [f for f in ["Malgun Gothic", "AppleGothic", "NanumGothic", "Noto Sans CJK KR"]
                               if f in _installed][:1] or ["sans-serif"]   # 한글 글꼴 (Windows/Mac/Linux)
plt.rcParams["axes.unicode_minus"] = False


def predict_window(model, data, t):
    n = len(data["ids"])
    out = []
    with torch.no_grad():
        for i in range(0, n, 4096):
            p = np.arange(i, min(i + 4096, n))
            x, f, _ = make_batch(data, p, np.full(len(p), t))
            out.append(inverse(data, p, model(x, f).numpy()))
    return np.vstack(out)


def main():
    import argparse
    from pathlib import Path
    ap = argparse.ArgumentParser()
    ap.add_argument("--models", default=str(C.MODELS), help="model.pt·config.json 폴더")
    ap.add_argument("--out", default=str(C.OUTPUTS), help="결과 저장 폴더 (train_log.csv도 여기서 읽음)")
    args = ap.parse_args()
    out_dir = Path(args.out)
    out_dir.mkdir(parents=True, exist_ok=True)

    data = load()
    qty = data["qty"]
    model, cfg = load_model(Path(args.models))
    _, _, test = window_starts(data)

    ys, lstm, base = [], [], []
    for t in test:
        ys.append(qty[:, t:t + C.OUTPUT_DAYS])
        lstm.append(predict_window(model, data, t))
        base.append(np.repeat(qty[:, t - 28:t].mean(axis=1, keepdims=True), C.OUTPUT_DAYS, axis=1))

    res = {"windows": []}
    for k, t in enumerate(test):
        e_l = np.abs(ys[k] - lstm[k]).mean()
        e_b = np.abs(ys[k] - base[k]).mean()
        res["windows"].append({"start": str(data["dates"][t]), "end": str(data["dates"][t + 13]),
                               "lstm_mae": float(e_l), "baseline_mae": float(e_b),
                               "improve_pct": float((e_b - e_l) / e_b * 100)})
        print(f"테스트 {k + 1} ({data['dates'][t]}~{data['dates'][t + 13]}): LSTM {e_l:.2f} | 4주 평균 {e_b:.2f} | 개선 {(e_b - e_l) / e_b * 100:.1f}%")

    Y, L, B = np.hstack(ys), np.hstack(lstm), np.hstack(base)
    err_l, err_b = np.abs(Y - L).mean(axis=1), np.abs(Y - B).mean(axis=1)   # 상품별 MAE
    res["overall"] = {"lstm_mae": float(err_l.mean()), "baseline_mae": float(err_b.mean())}
    sold = Y.sum(axis=1) > 0                       # 테스트 4주 동안 한 번이라도 팔린 상품
    res["sold_products"] = int(sold.sum())
    res["win_rate_pct"] = float((err_l[sold] < err_b[sold]).mean() * 100)
    res["sold_mae"] = {"lstm_mae": float(err_l[sold].mean()), "baseline_mae": float(err_b[sold].mean())}
    print(f"테스트 기간에 팔린 상품 {sold.sum():,}개 중 LSTM이 더 잘 맞힌 상품: {res['win_rate_pct']:.1f}%")

    cats = pd.Series(data["category"]).map(C.CATEGORY_NAMES).values
    res["by_category"] = []
    for name in C.CATEGORY_NAMES.values():
        m = cats == name
        res["by_category"].append({"category": name, "n": int(m.sum()),
                                   "lstm_mae": float(err_l[m].mean()), "baseline_mae": float(err_b[m].mean())})

    # 판매량 구간: 테스트 직전 8주 하루 평균 기준
    t0 = test[0]
    level = qty[:, t0 - 56:t0].mean(axis=1)
    bins = [("판매 없음 (0개)", level == 0), ("하루 1개 미만", (level > 0) & (level < 1)),
            ("하루 1~10개", (level >= 1) & (level < 10)), ("하루 10개 이상", level >= 10)]
    res["by_level"] = []
    for name, m in bins:
        res["by_level"].append({"level": name, "n": int(m.sum()),
                                "lstm_mae": float(err_l[m].mean()), "baseline_mae": float(err_b[m].mean())})
    for r in res["by_category"] + res["by_level"]:
        print(r)

    # ---- 그래프 1: 예시 상품 ----
    ex_ids = [12491, 8083]
    fig, axes = plt.subplots(1, 2, figsize=(12, 3.6))
    for ax, pid in zip(axes, ex_ids):
        i = int(np.where(data["ids"] == pid)[0][0])
        hist = np.arange(test[0] - 28, test[0])
        fut = np.arange(test[0], test[-1] + C.OUTPUT_DAYS)
        ax.plot(range(-28, 0), qty[i, hist], color="#A0A4AB", label="과거 실제")
        ax.plot(range(0, len(fut)), qty[i, fut], color="#1F2A37", lw=2, label="실제")
        ax.plot(range(0, len(fut)), np.concatenate([l[i] for l in lstm]), color="#C2410C", lw=2, label="LSTM")
        ax.plot(range(0, len(fut)), np.concatenate([b[i] for b in base]), color="#F5A25D", ls="--", label="최근 4주 평균")
        ax.axvline(0, color="#DAD7CE")
        ax.set_title(f"ID {pid}", fontsize=11)
        ax.set_xlabel("테스트 시작일(1/26)로부터 며칠")
        ax.spines[["top", "right"]].set_visible(False)
        res.setdefault("examples", []).append({"id": pid, "lstm_mae": float(err_l[i]), "baseline_mae": float(err_b[i])})
    axes[0].legend(frameon=False, fontsize=9)
    fig.tight_layout()
    fig.savefig(out_dir / "example_products.png", dpi=200)

    # ---- 그래프 2: 학습 곡선 ----
    log = pd.read_csv(out_dir / "train_log.csv")
    fig, ax = plt.subplots(figsize=(6, 3.6))
    ax.plot(log["epoch"], log["train_loss"], color="#A0A4AB", lw=2, label="학습 손실")
    ax.plot(log["epoch"], log["val_loss"], color="#C2410C", lw=2, label="검증 손실")
    ax.set_xlabel("epoch")
    ax.set_ylabel("MAE (정규화 값)")
    ax.spines[["top", "right"]].set_visible(False)
    ax.legend(frameon=False)
    fig.tight_layout()
    fig.savefig(out_dir / "train_curve.png", dpi=200)

    (out_dir / "results.json").write_text(json.dumps(res, ensure_ascii=False, indent=2))
    print("저장:", out_dir / "results.json", "+ 그래프 2개")


if __name__ == "__main__":
    main()
