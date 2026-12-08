# ai/ — 판매량 예측 AI (수요 예측)

상품별 최근 판매 기록으로 **앞으로 14일 하루 판매량**을 예측해 `demand_forecasts` 테이블에 저장한다.
모델은 **PatchTST(최근 56일 판매량)**. 이전 모델은 DLinear(28일) + Attention(56일, 달력) 앙상블. 설계 · 실험 결과 · 테이블 · 계산 규칙은 [`docs/AI_FORECAST.md`](../docs/AI_FORECAST.md) 참고.

## 폴더 구조
```
ai/
├─ requirements.txt
├─ models/              학습된 모델 (patchtst.pt, model_config.json) — git 에 포함
│  └─ previous/        이전 모델 (dlinear.pt, attention.pt: DLinear 28일 + Attention 56일 앙상블) — 지금은 쓰지 않음
├─ data/
│  ├─ demo/             시연용 판매 패턴 (demo_patterns.npy) — git 에 포함
│  ├─ raw/              DACON 원본 데이터 (git 제외, 재학습할 때만 필요)
│  └─ processed/        전처리 결과 (git 제외)
├─ results/             실험 결과 요약 (json · csv)
└─ src/
   ├─ predict_daily.py  매일 예측: 주문 기록 → 14일 예측 → DB 저장
   ├─ make_shop_history.py  시연용: DACON 판매 패턴 → 쇼핑몰 규모 과거 판매 CSV (백엔드가 과거 주문으로 만든다)
   ├─ train_final.py    최종 모델 학습 (models/ 에 저장)
   ├─ preprocess.py     DACON 데이터 전처리
   ├─ experiment.py     모델 코드 (PatchTST, DLinear, LSTM/GRU/Attention) · 실험 실행
   ├─ config.py, dataset.py
   └─ research/         실험 기록 (exp13, exp14, 키워드 · 공휴일 비교 등)
```

## 설치
```bash
cd ai
python -m venv .venv
.venv\Scripts\activate          # macOS/Linux: source .venv/bin/activate
pip install -r requirements.txt
```

> **`ImportError: DLL load failed ... 애플리케이션 제어 정책에서 이 파일을 차단했습니다`** 가 나오면
> Windows 11 "스마트 앱 컨트롤"이 아직 평판이 없는 최신 패키지 파일을 막은 것이다. 가상환경 안에서 검증된 버전으로 바꾸면 된다:
> `pip install "pandas==2.2.3" "sqlalchemy==2.0.36"`

## 실행
예측만 할 때는 DACON 데이터가 필요 없다 (`models/*.pt` 사용). DB 는 `backend/.env` 와 같은 `DB_PASSWORD` 를 환경변수로 넣는다 (또는 `--db-url`, `FORECAST_DB_URL`).
```bash
python src/make_shop_history.py --train "DACON train.csv 경로"   # 시연용 과거 판매 CSV → data/processed/shop_history.csv
python src/predict_daily.py --dry-run          # 저장 없이 결과만 확인
python src/predict_daily.py                    # DB 에 저장
python src/predict_daily.py --demo             # 주문 기록이 부족한 상품에 대회 패턴을 원래 규모로 빌려 씀
python src/predict_daily.py --csv sales.csv --out-csv forecast.csv   # DB 없이 CSV 로
```
재학습 (DACON 데이터를 `data/raw/` 에 넣은 뒤):
```bash
python src/preprocess.py && python src/train_final.py
```
