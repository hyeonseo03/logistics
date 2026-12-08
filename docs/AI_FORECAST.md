# AI 판매량 예측 (수요 예측) — 설계 · 연결 문서

이 문서는 `ai/` 폴더의 판매량 예측 AI를 쇼핑몰(backend · frontend)에 연결하기 위한 기준 문서다.
Claude Code 등으로 작업할 때 이 문서를 먼저 읽고, 여기 적힌 테이블 · API 모양을 그대로 따른다.

## 1. 한 줄 요약
상품마다 **최근 판매 기록**을 보고 **앞으로 14일 동안 하루에 몇 개 팔릴지** 예측해서,
관리자 화면에 **품절 예상일**과 **보충 추천 수량**을 보여 준다.

## 2. 어떤 AI를 쓰나 (실험으로 결정)
- DACON「LG Aimers 온라인 채널 제품 판매량 예측」데이터(상품 15,890개)로 실험
- AI 4종(LSTM · GRU · Attention · DLinear) × 조건(보는 기간 28/56일, 키워드, 달력 정보) 20가지 조합을 3번씩 학습해 **검증 기간 점수로** 비교
- 결과(상품 2,000개, 하루 평균 틀린 개수, 낮을수록 좋음)

| 방법 | 검증 | 테스트 |
|---|---|---|
| AI 없이 최근 4주 평균 | 8.75 | 7.72 |
| DLinear 28일 | 6.38 | 7.06 |
| 이전 최종: DLinear 28일 + Attention 56일 (달력) 평균 | 6.32 | 7.06 |
| LightGBM 28일 | 6.36 | 7.00 |
| TSMixer 56일 | 6.29 | 6.85 |
| PatchTST 28일 | 6.26 | 6.76 |
| **PatchTST 56일 · 최종** | **6.17** | **6.74** |

- 2단계 실험(`ai/experiments/exp15_new_models.py`)에서 DLinear 이후 나온 PatchTST · TSMixer · iTransformer, 트리 모델 LightGBM 을 같은 조건으로 추가 비교했다.
- PatchTST 56일이 검증 3.4% · 테스트 4.5% (DLinear 대비) 개선. 앙상블해도 0.2% 개선이라 1% 기준 미달 → **PatchTST 단독**을 쓴다.
- 판매량만 쓰므로 쇼핑몰 주문 기록만으로 동작한다 (브랜드 검색량 · 달력 정보 불필요).
- 전체 15,890개 상품 테스트(3회 평균): 4주 평균 11.07 → DLinear 10.15 → 이전 최종 10.00 → **PatchTST 9.55**
- 설 연휴 직후 2주(전체 상품): DLinear 11.86 → PatchTST 10.82

## 3. 모델 설명 (짧게)
- **PatchTST (최종)**: 최근 56일 판매량에서 최근 7일 평균(기준값)을 빼고, 7일씩 8개 조각(패치)으로 나눠 각 조각을 64차원으로 바꾼 뒤 Transformer 인코더(2층, 어텐션 4헤드)로 조각끼리의 관계를 계산 → 14일 예측 + 기준값
- (이전) **DLinear**: 최근 28일 판매량을 7일 평균(추세)과 나머지(잔차)로 나눠 각각 선형 계산 후 더함
- (이전) **Attention(LSTM + Attention)**: 최근 56일 판매량 + 달력을 날짜 순서대로 읽고 중요한 날에 더 큰 비중

## 4. 데이터 흐름
```
[매일 새벽 1회]
PostgreSQL orders + order_items (취소 · 회수완료 제외)
   → ai/src/predict_daily.py  (상품별 하루 판매량 정리 → PatchTST 로 14일 예측)
   → demand_forecasts 테이블에 저장 (상품 × 14일)
[관리자가 화면을 열 때]
backend  GET /api/admin/forecasts   → 재고(inventory)와 합쳐 품절 예상일 · 보충 추천 계산
frontend /admin/forecast            → 표 + 상품별 그래프
```

## 5. 테이블: demand_forecasts
| 컬럼 | 타입 | 설명 |
|---|---|---|
| id | BIGSERIAL PK | |
| product_id | BIGINT | products.id |
| base_date | DATE | 예측을 만든 기준일 (이날부터 14일 예측) |
| forecast_date | DATE | 예측 대상 날짜 (base_date ~ base_date + 13) |
| predicted_quantity | DOUBLE | 그날 예상 판매 개수 (소수) |
| model_name | VARCHAR(50) | "patchtst" (시연 데이터면 "(demo)" 붙음) |
| created_at | TIMESTAMP | 저장 시각 |

- 같은 base_date로 다시 실행하면 그 기준일 행을 지우고 새로 넣는다 (여러 번 실행해도 안전)
- 화면은 **가장 최근 base_date** 의 예측만 쓴다

## 6. 계산 규칙 (backend 에서)
- 판매 가능 재고 = 모든 물류센터의 (quantity − reservedQuantity) 합
- 7일 예상 판매 = 예측 1~7일 합, 14일 예상 판매 = 1~14일 합
- **품절 예상일** = 예측을 하루씩 더해 가다가 판매 가능 재고를 넘는 첫 날 (14일 안에 안 넘으면 null = "14일 이상 여유")
- **보충 추천 수량** = max(0, ceil(14일 예상 판매 − 판매 가능 재고))
- **상태**: 품절 예상일이 7일 이내 → DANGER(위험), 14일 이내 → WARNING(주의), 그 외 → SAFE(여유)

## 7. 실행
```bash
cd ai
python -m venv .venv && source .venv/bin/activate     # Windows: .venv\Scripts\activate
pip install -r requirements.txt
# (모델 다시 학습할 때만) DACON 데이터를 data/raw 에 넣고
python src/preprocess.py && python src/train_final.py
# 매일 예측 (backend/.env 와 같은 DB_PASSWORD 사용)
python src/predict_daily.py            # DB 에 저장
python src/predict_daily.py --dry-run  # 저장 없이 결과만 확인
python src/predict_daily.py --demo     # 시연용: 주문 기록이 부족한 상품은 대회 데이터 판매 패턴을 빌려 씀
```
백엔드가 [예측 다시 실행] · 새벽 자동 실행에서 가상환경 파이썬을 쓰게 하려면 `$env:APP_FORECAST_PYTHON = "C:\logistics\ai\.venv\Scripts\python.exe"` 를 설정한 같은 터미널에서 백엔드를 실행한다 (가상환경 파이썬을 쓰게 하는 설정. 실행 인자 `--app.forecast.python=../ai/.venv/Scripts/python.exe` 로 넣어도 같다).

학습된 모델(`ai/models/patchtst.pt`)은 저장소에 포함되어 있어서, 예측만 할 때는 DACON 데이터가 필요 없다. (`--demo` 는 ai/data/demo/demo_patterns.npy 사용)
