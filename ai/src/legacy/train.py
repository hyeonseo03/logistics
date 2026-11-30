"""STEP 6. LSTM 학습

실행: python src/train.py            (전체 상품)
      python src/train.py --sample 1000   (상품 1,000개로 빠르게 확인)
      python src/train.py                         (실험 1 = 최종 모델)
      python src/train.py --future                (실험 2: 미래 14일 달력 추가)
      python src/train.py --future --base-days 28 (실험 3: 기준 수준을 28일 평균으로)
결과: models/model.pt, models/config.json, outputs/train_log.csv
"""
import sys, pathlib; sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[1]))  # src/ 의 공용 모듈 사용
import argparse
import json
import time

import numpy as np
import torch
from torch import nn

import config as C
from dataset import N_FEATURES, N_FUTURE, load, make_batch, pairs, window_starts
from model import DemandLSTM


def evaluate_loss(model, data, prod, starts, loss_fn):
    model.eval()
    p, s = pairs(len(prod), starts)
    p = prod[p]
    total, n = 0.0, 0
    with torch.no_grad():
        for i in range(0, len(p), 4096):
            x, f, y = make_batch(data, p[i:i + 4096], s[i:i + 4096])
            total += loss_fn(model(x, f), y).item() * len(y)
            n += len(y)
    return total / n


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--sample", type=int, default=0, help="상품 일부만 써서 빠르게 확인")
    ap.add_argument("--epochs", type=int, default=C.MAX_EPOCHS)
    ap.add_argument("--future", action="store_true", help="미래 14일 달력도 입력 (실험 2·3)")
    ap.add_argument("--base-days", type=int, default=C.BASE_DAYS, help="기준 수준을 잡을 최근 일수 (실험 3: 28)")
    args = ap.parse_args()

    torch.manual_seed(C.SEED)
    rng = np.random.default_rng(C.SEED)
    data = load()
    n = len(data["ids"])
    prod = np.arange(n) if not args.sample else rng.choice(n, args.sample, replace=False)
    train_starts, val_starts, _ = window_starts(data)
    p_idx, s_idx = pairs(len(prod), train_starts)
    p_idx = prod[p_idx]
    print(f"학습 쌍 {len(p_idx):,}개 | 검증 쌍 {len(prod) * len(val_starts):,}개 | 스레드 {torch.get_num_threads()}")

    model = DemandLSTM(N_FEATURES, n_future=N_FUTURE, future=args.future, base_days=args.base_days)
    print("파라미터 수:", sum(p.numel() for p in model.parameters()))
    opt = torch.optim.Adam(model.parameters(), lr=C.LR)
    sched = torch.optim.lr_scheduler.ReduceLROnPlateau(opt, factor=0.5, patience=2)
    loss_fn = nn.L1Loss()   # MAE

    best, bad, log = float("inf"), 0, []
    C.MODELS.mkdir(exist_ok=True)
    C.OUTPUTS.mkdir(exist_ok=True)
    for epoch in range(1, args.epochs + 1):
        t0 = time.time()
        model.train()
        order = rng.permutation(len(p_idx))
        run, cnt = 0.0, 0
        for i in range(0, len(order), C.BATCH):
            b = order[i:i + C.BATCH]
            x, f, y = make_batch(data, p_idx[b], s_idx[b])
            opt.zero_grad()
            loss = loss_fn(model(x, f), y)
            loss.backward()
            nn.utils.clip_grad_norm_(model.parameters(), 1.0)
            opt.step()
            run += loss.item() * len(b)
            cnt += len(b)
        val = evaluate_loss(model, data, prod, val_starts, loss_fn)
        sched.step(val)
        log.append({"epoch": epoch, "train_loss": run / cnt, "val_loss": val, "sec": time.time() - t0})
        print(f"epoch {epoch:2d} | train {run / cnt:.4f} | val {val:.4f} | {time.time() - t0:.0f}s", flush=True)
        if val < best - 1e-4:
            best, bad = val, 0
            torch.save(model.state_dict(), C.MODELS / "model.pt")
        else:
            bad += 1
            if bad >= C.PATIENCE:
                print(f"검증 오차가 {C.PATIENCE}번 연속 줄지 않아 멈춥니다")
                break

    import csv
    with open(C.OUTPUTS / "train_log.csv", "w", newline="") as f:
        w = csv.DictWriter(f, fieldnames=log[0].keys())
        w.writeheader()
        w.writerows(log)
    cfg = {"input_days": C.INPUT_DAYS, "output_days": C.OUTPUT_DAYS, "n_features": N_FEATURES,
           "n_future": N_FUTURE, "future_calendar": args.future, "base_days": args.base_days,
           "features": ["sales_scaled", "price", "dow_sin", "dow_cos", "weekend", "holiday"],
           "hidden": C.HIDDEN, "layers": C.LAYERS, "dropout": C.DROPOUT,
           "best_val_loss": best, "epochs_run": len(log), "train_end": C.TRAIN_END}
    (C.MODELS / "config.json").write_text(json.dumps(cfg, indent=2))
    print("최고 검증 손실:", round(best, 4), "| 저장: models/model.pt")


if __name__ == "__main__":
    main()
