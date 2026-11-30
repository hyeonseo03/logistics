"""STEP 9. 매일 예측 배치 (쇼핑몰 연결용)

최근 56일 판매 기록을 읽어 다음 14일 판매량을 예측하고 저장합니다.

  CSV로 실행 (DB 없이 확인):
    python src/predict.py --csv recent_sales.csv --out forecast.csv
      recent_sales.csv 형식: product_id,dacon_id,sales_date,quantity  (상품별 최근 56일)

  PostgreSQL로 실행 (쇼핑몰 DB와 연결):
    DATABASE_URL=postgresql://postgres:비밀번호@localhost:5432/logistics python src/predict.py --db
      읽는 테이블: daily_sales(product_id, sales_date, quantity), product_mapping(product_id, dacon_id)
      쓰는 테이블: demand_forecast(product_id, forecast_date, predicted_qty, created_at)

dacon_id는 정규화 값(scaler.json)을 고르는 데 씁니다. 짝이 없는 상품은 예측하지 않고
백엔드가 '최근 4주 평균'으로 대신 계산합니다.
"""
import sys, pathlib; sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[1]))  # src/ 의 공용 모듈 사용
import argparse
import json
import os
from datetime import date, timedelta

import numpy as np
import pandas as pd
import torch

import config as C
from model import load_model
from preprocess import korean_holidays


def build_input(hist: pd.DataFrame, scaler: dict, today: date):
    """hist: 한 상품의 최근 56일 (sales_date, quantity) → x (1, 56, 6), f (1, 14, 4)"""
    days = pd.date_range(today - timedelta(days=C.INPUT_DAYS), periods=C.INPUT_DAYS)
    q = hist.set_index("sales_date")["quantity"].reindex(days, fill_value=0).to_numpy(np.float32)
    mean, std = scaler
    scaled = (np.log1p(q) - mean) / std
    dow = days.dayofweek.values
    x = np.stack([scaled, np.zeros_like(scaled),               # 가격 변화 없음으로 가정
                  np.sin(2 * np.pi * dow / 7), np.cos(2 * np.pi * dow / 7),
                  (dow >= 5).astype(np.float32), korean_holidays(days)], axis=1)
    fut = pd.date_range(today, periods=C.OUTPUT_DAYS)
    fd = fut.dayofweek.values
    f = np.stack([np.sin(2 * np.pi * fd / 7), np.cos(2 * np.pi * fd / 7),
                  (fd >= 5).astype(np.float32), korean_holidays(fut)], axis=1)
    return (torch.from_numpy(x[None].astype(np.float32)), torch.from_numpy(f[None].astype(np.float32)),
            mean, std)


def run(sales: pd.DataFrame, today: date) -> pd.DataFrame:
    scaler = json.loads((C.MODELS / "scaler.json").read_text())
    model, _ = load_model(C.MODELS)
    sales["sales_date"] = pd.to_datetime(sales["sales_date"])
    rows = []
    for (pid, did), g in sales.groupby(["product_id", "dacon_id"]):
        if str(int(did)) not in scaler:
            continue
        x, f, mean, std = build_input(g, scaler[str(int(did))], today)
        with torch.no_grad():
            pred = np.clip(np.expm1(model(x, f).numpy()[0] * std + mean), 0, None)
        for k, v in enumerate(pred):
            rows.append({"product_id": int(pid), "forecast_date": today + timedelta(days=k),
                         "predicted_qty": round(float(v), 2)})
    return pd.DataFrame(rows)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--csv")
    ap.add_argument("--out", default="forecast.csv")
    ap.add_argument("--db", action="store_true")
    ap.add_argument("--today", help="기준일 YYYY-MM-DD (기본: 오늘)")
    args = ap.parse_args()
    today = date.fromisoformat(args.today) if args.today else date.today()

    if args.db:
        from sqlalchemy import create_engine, text   # pip install sqlalchemy psycopg2-binary
        eng = create_engine(os.environ["DATABASE_URL"])
        sales = pd.read_sql(text("""
            SELECT s.product_id, m.dacon_id, s.sales_date, s.quantity
            FROM daily_sales s JOIN product_mapping m ON m.product_id = s.product_id
            WHERE s.sales_date >= :since AND s.sales_date < :today"""),
            eng, params={"since": today - timedelta(days=C.INPUT_DAYS), "today": today})
        out = run(sales, today)
        out["created_at"] = pd.Timestamp.now()
        with eng.begin() as conn:
            conn.execute(text("DELETE FROM demand_forecast WHERE created_at::date = CURRENT_DATE"))
        out.to_sql("demand_forecast", eng, if_exists="append", index=False)
        print(f"{out['product_id'].nunique()}개 상품 예측을 demand_forecast에 저장")
    else:
        out = run(pd.read_csv(args.csv), today)
        out.to_csv(args.out, index=False)
        print(out.groupby("product_id")["predicted_qty"].mean().round(1).rename("하루 평균 예측").to_string())
        print("저장:", args.out)


if __name__ == "__main__":
    main()
