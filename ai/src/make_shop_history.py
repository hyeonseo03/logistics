"""시연용 쇼핑몰 판매 기록 만들기: DACON 판매 패턴 → 우리 쇼핑몰 규모로 줄인 최근 N일 판매 CSV

DACON 대회 데이터(train.csv: 상품별 하루 판매 수량)에서 꾸준히 팔린 상품을 골라
'요일 · 추세 · 들쭉날쭉함' 같은 판매 패턴만 빌려 오고, 수량은 쇼핑몰 규모(하루 평균 0.3~2.5개)로 줄인다.

결과 CSV (상품 이름 · ID 같은 대회 정보는 넣지 않는다, git 에도 올리지 않는다: data/processed/)
  slot,days_ago,quantity
  0,90,2        ← 쇼핑몰 상품 중 id 가 가장 작은 상품의 90일 전 판매 2개
  ...
백엔드 DemoHistoryInitializer 가 이 파일을 읽어 과거 주문(배송완료)으로 만든다.

실행 예
  python src/make_shop_history.py --train "C:/Users/.../train.csv"
"""
import argparse
from pathlib import Path

import numpy as np
import pandas as pd

ROOT = Path(__file__).resolve().parents[1]


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--train", default=str(ROOT / "data" / "raw" / "train.csv"), help="DACON train.csv 경로")
    ap.add_argument("--products", type=int, default=50, help="만들 상품 수 (쇼핑몰 상품 수 이상이면 남는 건 무시됨)")
    ap.add_argument("--days", type=int, default=90, help="최근 며칠치 판매를 만들지 (예측 모델은 최근 56일을 본다)")
    ap.add_argument("--min-mean", type=float, default=0.3, help="쇼핑몰 상품 하루 평균 판매 (최소)")
    ap.add_argument("--max-mean", type=float, default=2.5, help="쇼핑몰 상품 하루 평균 판매 (최대)")
    ap.add_argument("--seed", type=int, default=7)
    ap.add_argument("--out", default=str(ROOT / "data" / "processed" / "shop_history.csv"))
    a = ap.parse_args()
    rng = np.random.default_rng(a.seed)

    # 1) 상품별 하루 판매 수량 (가로: 날짜). 맨 앞 6칸은 ID · 제품 · 분류 · 브랜드
    train = pd.read_csv(a.train)
    q = train.iloc[:, 6:].to_numpy(np.float32)[:, -a.days:]   # 대회 기간의 마지막 N일

    # 2) 패턴을 빌려 올 상품 고르기: N일 중 70% 이상 팔렸고, 하루 평균 3~50개 (너무 적으면 0만 많고, 너무 많으면 특이)
    mean = q.mean(1)
    sold_ratio = (q > 0).mean(1)
    candidates = np.flatnonzero((sold_ratio >= 0.7) & (mean >= 3) & (mean <= 50))
    if len(candidates) < a.products:
        raise SystemExit(f"조건에 맞는 상품이 {len(candidates)}개뿐입니다 (필요: {a.products})")
    picked = rng.choice(candidates, a.products, replace=False)

    # 3) 규모 줄이기: 상품마다 목표 하루 평균을 정하고 같은 비율로 줄인다
    #    소수는 '확률적으로 반올림' (2.3 → 70% 확률로 2, 30% 확률로 3) → 평균은 유지되고 0인 날도 자연스럽게 생김
    targets = rng.uniform(a.min_mean, a.max_mean, a.products)
    rows = []
    for slot, (i, target) in enumerate(zip(picked, targets)):
        scaled = q[i] * (target / mean[i])
        whole = np.floor(scaled)
        qty = (whole + (rng.random(a.days) < (scaled - whole))).astype(int)
        for d in range(a.days):
            if qty[d] > 0:
                rows.append((slot, a.days - d, int(qty[d])))   # d=0 이 가장 오래된 날 → days_ago = N

    out = Path(a.out)
    out.parent.mkdir(parents=True, exist_ok=True)
    pd.DataFrame(rows, columns=["slot", "days_ago", "quantity"]).to_csv(out, index=False)
    total = sum(r[2] for r in rows)
    print(f"상품 {a.products}개 × {a.days}일 → 판매 {len(rows)}줄, 총 {total}개 (하루 평균 {total / a.days:.1f}개) 저장: {out}")


if __name__ == "__main__":
    main()
