"""STEP 3. 데이터 정리

train.csv(판매 수량)와 sales.csv(판매 금액)를 읽어서 모델이 바로 쓸 수 있는 배열로 바꿉니다.
  1) 가격 = 판매 금액 ÷ 판매 수량 (안 팔린 날은 직전 가격으로 채움)
  2) 날짜 정보 = 요일(sin·cos), 주말, 공휴일·명절
  3) 크기 맞추기 = log1p 변환 후 상품별 평균·표준편차로 정규화 (학습 기간 값만 사용)

실행: python src/preprocess.py
결과: data/processed/dataset.npz, models/scaler.json
"""
import json
import warnings

import numpy as np
import pandas as pd

import config as C

META = ["ID", "제품", "대분류", "중분류", "소분류", "브랜드"]


def korean_holidays(dates: pd.DatetimeIndex) -> np.ndarray:
    try:
        import holidays
        kr = holidays.KR(years=sorted(set(dates.year)))
        days = set(pd.Timestamp(d) for d in kr.keys())
    except ImportError:
        days = set(pd.to_datetime(C.FALLBACK_HOLIDAYS))
    return np.array([d in days for d in dates], dtype=np.float32)


def main():
    train = pd.read_csv(C.RAW / "train.csv")
    sales = pd.read_csv(C.RAW / "sales.csv")
    assert (train["ID"].values == sales["ID"].values).all(), "두 파일의 상품 순서가 다릅니다"

    date_cols = [c for c in train.columns if c not in META]
    dates = pd.to_datetime(date_cols)
    qty = train[date_cols].to_numpy(np.float32)            # (상품 수, 날짜 수)
    amount = sales[date_cols].to_numpy(np.float32)
    print(f"상품 {qty.shape[0]:,}개 × {qty.shape[1]}일 ({date_cols[0]} ~ {date_cols[-1]})")

    t_end = dates.get_loc(pd.Timestamp(C.TRAIN_END)) + 1   # 학습 기간 길이

    # ---- 1) 가격 ----
    with np.errstate(divide="ignore", invalid="ignore"):
        price = np.where(qty > 0, amount / qty, np.nan)
    price = pd.DataFrame(price).ffill(axis=1).bfill(axis=1).to_numpy(np.float32)
    with warnings.catch_warnings():                       # 한 번도 안 팔린 상품은 기준 가격이 없음
        warnings.simplefilter("ignore", RuntimeWarning)
        ref = np.nanmedian(price[:, :t_end], axis=1)
    with np.errstate(divide="ignore", invalid="ignore"):
        price_feat = np.log(price / ref[:, None])
    price_feat = np.nan_to_num(price_feat, nan=0.0, posinf=0.0, neginf=0.0).clip(-2, 2).astype(np.float32)

    # ---- 2) 날짜 정보 (모든 상품 공통) ----
    dow = dates.dayofweek.values
    day_feat = np.stack([
        np.sin(2 * np.pi * dow / 7),
        np.cos(2 * np.pi * dow / 7),
        (dow >= 5).astype(np.float32),
        korean_holidays(dates),
    ], axis=1).astype(np.float32)                          # (날짜 수, 4)

    # ---- 3) 크기 맞추기 (학습 기간 통계만 사용 → 테스트 정보가 새지 않게) ----
    log_qty = np.log1p(qty)
    mean = log_qty[:, :t_end].mean(axis=1)
    std = log_qty[:, :t_end].std(axis=1)
    std[std < 1e-3] = 1.0
    scaled = ((log_qty - mean[:, None]) / std[:, None]).astype(np.float32)

    C.PROCESSED.mkdir(parents=True, exist_ok=True)
    C.MODELS.mkdir(parents=True, exist_ok=True)
    np.savez_compressed(
        C.PROCESSED / "dataset.npz",
        qty=qty, scaled=scaled, price_feat=price_feat, day_feat=day_feat,
        mean=mean, std=std, ids=train["ID"].values, category=train["대분류"].values.astype(str),
        dates=np.array(date_cols),
    )
    scaler = {str(i): [float(m), float(s)] for i, m, s in zip(train["ID"].values, mean, std)}
    (C.MODELS / "scaler.json").write_text(json.dumps(scaler))
    print("공휴일 수:", int(day_feat[:, 3].sum()), "| 저장:", C.PROCESSED / "dataset.npz")


if __name__ == "__main__":
    main()
