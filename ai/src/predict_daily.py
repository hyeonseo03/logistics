"""매일 판매량 예측: 쇼핑몰 주문 기록 → DLinear + Attention 앙상블 → demand_forecasts 테이블

흐름
  1) 주문 기록 읽기: orders + order_items 에서 상품별 · 날짜별 판매 개수 (취소 · 회수완료 주문은 제외)
  2) 상품마다 최근 기록을 하루 단위로 정리 (판매 없는 날은 0)
  3) DLinear(최근 28일) 와 Attention(최근 56일 + 요일 · 주말 · 공휴일) 로 다음 14일 예측 → 두 예측의 평균
  4) demand_forecasts 테이블에 저장 (같은 기준일 예측은 지우고 새로 저장 → 여러 번 실행해도 안전)

실행 예
  python src/predict_daily.py                              # DB 연결 (환경변수 DB_PASSWORD 또는 FORECAST_DB_URL)
  python src/predict_daily.py --today 2026-12-01 --dry-run # 저장하지 않고 결과만 출력
  python src/predict_daily.py --csv sales.csv --out-csv forecast.csv   # DB 없이 CSV 로 (product_id,date,quantity)
  python src/predict_daily.py --demo                       # 시연용: 주문 기록이 부족한 상품에 대회 데이터의 판매 패턴을 빌려 씀
"""
import argparse, datetime as dt, json, os, sys
from pathlib import Path
import numpy as np, pandas as pd, torch

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(Path(__file__).resolve().parent))
import experiment as E  # DLinear, RNNModel (학습 때와 같은 모델 코드)

H = 14
HISTORY_DAYS = 365           # 정규화(평균 · 표준편차)에 쓰는 과거 기간
SKIP_STATUSES = ("CANCELED", "RETURNED")

SALES_SQL = """
SELECT oi.product_id AS product_id, o.created_at AS created_at, oi.quantity AS quantity
FROM order_items oi JOIN orders o ON o.id = oi.order_id
WHERE o.status NOT IN ('CANCELED', 'RETURNED') AND o.created_at >= :since AND o.created_at < :until
"""   # 날짜별 합계는 pandas 에서 계산 (DB 종류에 상관없이 동작)
CREATE_SQL = """
CREATE TABLE IF NOT EXISTS demand_forecasts (
    id BIGSERIAL PRIMARY KEY,
    product_id BIGINT NOT NULL,
    base_date DATE NOT NULL,
    forecast_date DATE NOT NULL,
    predicted_quantity DOUBLE PRECISION NOT NULL,
    model_name VARCHAR(50) NOT NULL,
    created_at TIMESTAMP NOT NULL
)"""


def day_features(dates):
    """학습 때와 같은 달력 정보: 요일 sin · cos, 주말, 공휴일 (요일: 월=0)"""
    try:
        import holidays
        kr = holidays.KR(years=sorted({d.year for d in dates}))
        is_hol = [d in kr for d in dates]
    except ImportError:
        is_hol = [False] * len(dates)
    dow = np.array([d.weekday() for d in dates])
    return np.stack([np.sin(2 * np.pi * dow / 7), np.cos(2 * np.pi * dow / 7), (dow >= 5), np.array(is_hol)], 1).astype(np.float32)


def load_models():
    cfg = json.loads((ROOT / "models" / "model_config.json").read_text(encoding="utf-8"))  # 한국어 윈도우 기본(cp949)으로 읽으면 한글에서 깨진다
    dl = E.DLinear(cfg["models"]["dlinear"]["days"]); dl.load_state_dict(torch.load(ROOT / "models" / "dlinear.pt")); dl.eval()
    at = E.RNNModel(5, "attn", 64, 2); at.load_state_dict(torch.load(ROOT / "models" / "attention.pt")); at.eval()
    return dl, at, cfg


def demo_history(product_ids, n_days):
    """시연용: 대회 데이터에서 뽑아 둔 판매 패턴(하루 평균 3~30개 팔리는 상품 200개, 365일)을 쇼핑몰 상품의 과거 판매로 빌려 씀"""
    pat = np.load(ROOT / "data" / "demo" / "demo_patterns.npy").astype(np.float32)
    pick = np.random.default_rng(7).choice(len(pat), len(product_ids), replace=False)
    return pat[pick][:, -n_days:]


def predict(sales, product_ids, today, demo=False):
    """sales: DataFrame(product_id, date, quantity) → DataFrame(product_id, forecast_date, dlinear, attention, predicted_quantity)"""
    dl, at, _ = load_models()
    dates = [today - dt.timedelta(days=i) for i in range(HISTORY_DAYS, 0, -1)]          # 어제까지 365일
    col = {d: i for i, d in enumerate(dates)}; row = {p: i for i, p in enumerate(product_ids)}
    Q = np.zeros((len(product_ids), len(dates)), np.float32)
    for r in sales.itertuples():
        if r.product_id in row and r.date in col: Q[row[r.product_id], col[r.date]] += r.quantity
    if demo:
        sparse = (Q[:, -56:] > 0).sum(1) < 14                                          # 최근 56일 중 판매일이 14일 미만
        if sparse.any(): Q[sparse] = demo_history(np.array(product_ids)[sparse], len(dates))
    # 정규화: 상품마다 '처음 팔린 날 이후' 기록으로 평균 · 표준편차 (판매 시작 전의 0은 빼야 수준이 왜곡되지 않음)
    lq = np.log1p(Q); mean = np.zeros(len(Q), np.float32); std = np.ones(len(Q), np.float32)
    for i in range(len(Q)):
        nz = np.flatnonzero(Q[i])
        if len(nz):
            seg = lq[i, nz[0]:]; mean[i] = seg.mean(); std[i] = seg.std() if seg.std() >= 1e-3 else 1.0
    Z = (lq - mean[:, None]) / std[:, None]
    F = day_features(dates)
    with torch.no_grad():
        x_dl = torch.from_numpy(Z[:, -28:, None].copy())
        x_at = torch.from_numpy(np.concatenate([Z[:, -56:, None], np.broadcast_to(F[None, -56:], (len(Z), 56, 4))], 2).copy())
        back = lambda p: np.clip(np.expm1(p.numpy() * std[:, None] + mean[:, None]), 0, None)
        p_dl, p_at = back(dl(x_dl)), back(at(x_at))
    p_ens = (p_dl + p_at) / 2
    never = Q.sum(1) == 0                                                              # 한 번도 안 팔린 상품은 0
    p_dl[never] = p_at[never] = p_ens[never] = 0
    out = []
    for i, p in enumerate(product_ids):
        for h in range(H):
            out.append(dict(product_id=int(p), forecast_date=today + dt.timedelta(days=h),
                            dlinear=round(float(p_dl[i, h]), 2), attention=round(float(p_at[i, h]), 2), predicted_quantity=round(float(p_ens[i, h]), 2)))
    return pd.DataFrame(out)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--today", default=dt.date.today().isoformat(), help="예측 기준일 (이날부터 14일 예측)")
    ap.add_argument("--csv", help="DB 대신 판매 기록 CSV (product_id,date,quantity)")
    ap.add_argument("--out-csv", help="예측 결과를 CSV 로도 저장")
    ap.add_argument("--db-url", default=os.getenv("FORECAST_DB_URL"))
    ap.add_argument("--dry-run", action="store_true", help="DB 에 저장하지 않음")
    ap.add_argument("--demo", action="store_true", help="주문 기록이 부족한 상품에 대회 데이터 판매 패턴을 빌려 씀 (시연용)")
    a = ap.parse_args()
    today = dt.date.fromisoformat(a.today)
    since = today - dt.timedelta(days=HISTORY_DAYS)

    engine = None
    if a.csv:
        sales = pd.read_csv(a.csv, parse_dates=["date"]); sales["date"] = sales["date"].dt.date
        product_ids = sorted(sales.product_id.unique())
    else:
        from sqlalchemy import create_engine, text
        url = a.db_url or f"postgresql+psycopg2://postgres:{os.getenv('DB_PASSWORD', '')}@localhost:5432/logistics"
        engine = create_engine(url)
        with engine.connect() as c:
            sales = pd.read_sql(text(SALES_SQL), c, params={"since": since, "until": today})
            product_ids = [int(r[0]) for r in c.execute(text("SELECT id FROM products ORDER BY id"))]
        sales["date"] = pd.to_datetime(sales["created_at"]).dt.date
        sales = sales.groupby(["product_id", "date"], as_index=False)["quantity"].sum()

    fc = predict(sales, product_ids, today, demo=a.demo)
    summary = fc.groupby("product_id").predicted_quantity.sum().round(1)
    print(f"기준일 {today} · 상품 {len(product_ids)}개 · 14일 예상 판매 합계(상품별):\n{summary.to_string()}")
    if a.out_csv: fc.to_csv(a.out_csv, index=False); print("CSV 저장:", a.out_csv)
    if engine is not None and not a.dry_run:
        from sqlalchemy import text
        now = dt.datetime.now()
        rows = [dict(product_id=r.product_id, base_date=today, forecast_date=r.forecast_date, predicted_quantity=r.predicted_quantity,
                     model_name="dlinear+attention" + ("(demo)" if a.demo else ""), created_at=now) for r in fc.itertuples()]
        with engine.begin() as c:
            if engine.dialect.name == "postgresql": c.execute(text(CREATE_SQL))
            c.execute(text("DELETE FROM demand_forecasts WHERE base_date = :d"), {"d": today})
            c.execute(text("INSERT INTO demand_forecasts (product_id, base_date, forecast_date, predicted_quantity, model_name, created_at) "
                           "VALUES (:product_id, :base_date, :forecast_date, :predicted_quantity, :model_name, :created_at)"), rows)
        print(f"demand_forecasts 에 {len(rows)}행 저장")


if __name__ == "__main__":
    main()
