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
| Attention 56일 (달력) | 6.46 | 7.26 |
| **DLinear 28일 + Attention 56일 (달력) 평균** | **6.32** | **7.06** |

- 쇼핑몰에는 대회의 브랜드 검색량(키워드) 데이터가 없어서, 키워드 없이 동작하는 **DLinear + Attention(달력) 앙상블**을 쓴다.
- 전체 15,890개 상품 확인(키워드 포함 조합): 4주 평균 11.08 → DLinear 10.15 → 앙상블 10.00

## 3. 모델 설명 (짧게)
- **DLinear**: 최근 28일 판매량을 7일 평균(큰 흐름)과 나머지(자잘한 변화)로 나눠 각각 직선 계산 후 더함. 학습할 숫자 812개
- **Attention(LSTM + Attention)**: 최근 56일 판매량 + 요일 · 주말 · 공휴일을 날짜 순서대로 읽고, 중요한 날에 더 큰 비중을 둠
- **앙상블**: 두 모델 예측의 평균. 평소엔 DLinear, 명절 직후엔 Attention이 강해서 서로 보완

## 4. 데이터 흐름
```
[매일 새벽 1회]
PostgreSQL orders + order_items (취소 · 회수완료 제외)
   → ai/src/predict_daily.py  (상품별 하루 판매량 정리 → 두 모델 예측 → 평균)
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
| model_name | VARCHAR(50) | "dlinear+attention" (시연 데이터면 "(demo)" 붙음) |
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
학습된 모델(`ai/models/*.pt`)은 저장소에 포함되어 있어서, 예측만 할 때는 DACON 데이터가 필요 없다. (`--demo` 는 ai/data/demo/demo_patterns.npy 사용)
