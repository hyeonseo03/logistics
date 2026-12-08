# LOGISTICS — 주문해도 되돌릴 수 있는 물류

AI 물류·유통 플랫폼 학습 프로젝트입니다.
쇼핑몰(상품 → 장바구니 → 주문)과 물류(센터별 재고 → 출고 → 배송 → 도착 예측)를 한 흐름으로 연결하고,
**주문한 뒤에도 배송 단계에 맞게 되돌릴 수 있는 것**(출고 전 즉시 취소 / 출고 후 회수)을 핵심으로 만들었습니다.

```
logistics/
├─ frontend/   Next.js 쇼핑몰 + 관리자 화면 (http://localhost:3000)
├─ backend/    Spring Boot REST API (http://localhost:8080)
├─ ai/         AI 수요 예측 (Python · PyTorch): 상품별 14일 판매 예측 → 품절 예상일 · 보충 추천
└─ docs/       API · ERD · 시연 순서 · AI 설계 · 화면별 API 정리 · history/(작업 기록)
```

## 주요 기능

**고객**
- 회원가입·로그인 (JWT). 로그인이 필요한 화면은 `/login?redirect=원래주소` 로 갔다가 로그인 후 돌아온다
- 장보기형 홈: 카테고리 31개 바로가기, **오늘의 특가**(할인율 30% 이상, 자정까지 카운트다운), **지금 많이 팔리는 상품**(최근 7일 판매량 순위), 세일, 신상품
- 헤더: 검색창, 전체 카테고리 메뉴, 신상품 · 베스트 · 세일 · 오늘의 특가 바로가기
- 상품 목록(카테고리·세일만 보기·신상품/판매량/혜택/가격순)·상세: 할인율 + 할인가 + 정가 취소선, 재고 배지(구매 가능 / 품절 임박 / 품절), 당일 출고, 예상 도착일, 사진이 없으면 카테고리 이모지 일러스트
- 할인: 상품마다 할인율(0~90%). 장바구니·주문은 할인가로 계산하고, 주문 당시 가격을 저장한다
- 장바구니(서버 저장), 주문/결제(모의 결제), 저장된 배송지 선택
- **단계별 되돌리기**: 주문완료·포장 단계면 즉시 취소+환불, 출고 이후면 회수 요청 → 회수 완료 시 재고 복구+환불. 버튼을 누르기 전에 "지금 취소하면 어떻게 되는지"를 보여준다
- 배송 조회: 4단계 타임라인, 배송 이력, **도착 예상 시각**(센터 처리 → 고속도로 이동 → 캠프 분류 → 집 앞 배송 구간별 계산)
- 마이페이지: 주문 목록, 배송 조회, 취소 내역, 반품(회수) 내역, 재입고 알림, 내 정보(비밀번호 재확인 후 수정), 배송지 관리
- AI 도우미: "내 주문 어디쯤이야?", "언제 도착해?", "지금 취소하면?", 상품 검색 (규칙 기반, 나중에 AI 모델로 교체할 수 있게 인터페이스로 분리)

**관리자** (`/admin`, ADMIN 만) — 메뉴 4개, 메뉴 안은 탭
- **대시보드** [요약 · 매출·통계 · 회원]: 오늘 주문·매출, 상태별 주문 수, 품절 임박·AI 품절 위험, 지연 배송, 최근 7일 차트 / 14일 매출·카테고리별 매출·인기 상품 / 회원 목록
- **주문·배송** [주문 · 배송]: 주문 상태 변경(포장 → 출고 → 배송중 → 배송완료, 회수 완료) / 배송 목록(예상 도착·지연)
- **상품·재고** [상품 · 재고]: 상품 등록·수정·삭제·할인율 + 사진 업로드(jpg·png·webp, 5MB 이하) / 물류센터별 재고 조정
  - 상품 사진: Pixabay API 로 자동 검색 (키는 환경변수, 백엔드만 사용, 서버에 내려받아 저장). 후보 3장 중 고르기, 사진 없는 상품 한 번에 채우기.
    검색어의 첫 단어(사진 속 물건)가 태그에 있는 사진을 먼저 고른다 (예: 강아지 사료 `kibble dog food` → 강아지가 아니라 사료 사진)
- **수요 예측**: 상품별 14일 판매 예측 → 품절 예상일 · 보충 추천 ([`docs/AI_FORECAST.md`](docs/AI_FORECAST.md))

**백엔드에서 신경 쓴 점**
- 동시 주문에도 정확한 재고: "판매가능재고 ≥ 주문 수량" 조건을 넣은 UPDATE 한 줄로 예약 → 마지막 1개에 100명이 동시에 주문해도 1명만 성공 (`StockConcurrencyTest`)
- 고객 취소와 관리자 출고가 동시에 오면 `@Version` 낙관적 락으로 한쪽만 성공, 같은 취소 요청이 여러 번 와도 한 번만 처리(멱등)
- 같은 이메일로 동시에 가입해도 500 이 아니라 409 (`SignupTest`)
- 에러 응답은 항상 `{ "code": "...", "message": "..." }`

## AI 수요 예측

상품마다 최근 판매 기록을 보고 **앞으로 14일 동안 하루에 몇 개 팔릴지** 예측해서, 관리자 화면(`/admin/forecast`)에 품절 예상일과 보충 추천 수량을 보여준다.
Python(`ai/src/predict_daily.py`)이 예측해 `demand_forecasts` 테이블에 저장하고, 백엔드가 재고와 합쳐 계산한다. 자세한 내용은 [`docs/AI_FORECAST.md`](docs/AI_FORECAST.md).

**어떤 모델을 왜 골랐나**
- DACON「LG Aimers 온라인 채널 제품 판매량 예측」데이터로 LSTM · GRU · Attention · DLinear 4종 × 20가지 조건을 3번씩 학습해 **검증 점수로** 비교했다.
- 이어서 DLinear 이후 나온 최신 모델 PatchTST · TSMixer · iTransformer 와 트리 모델 LightGBM 을 같은 조건으로 추가 비교했다 (`ai/experiments/exp15_new_models.py`).
- 가장 좋은 것은 **PatchTST(최근 56일 판매량, 7일씩 8조각)**. 다른 모델과 앙상블해도 개선이 1% 미만이라 단독으로 쓴다. 판매량만 쓰므로 쇼핑몰 주문 기록만으로 동작한다.

| 방법 (상품 2,000개, 하루 평균 틀린 개수 · 낮을수록 좋음) | 검증 | 테스트 |
|---|---|---|
| AI 없이 최근 4주 평균 | 8.75 | 7.72 |
| DLinear 28일 | 6.38 | 7.06 |
| 이전 최종: DLinear 28일 + Attention 56일 (달력) 평균 | 6.32 | 7.06 |
| TSMixer 56일 (2023) | 6.29 | 6.85 |
| **PatchTST 56일 (2023) · 최종** | **6.17** | **6.74** |

전체 15,890개 상품 테스트: 4주 평균 11.07 → DLinear 10.15 → 이전 최종 10.00 → **PatchTST 9.55**

## 기술 스택

| 구분 | 사용 기술 |
|---|---|
| 프론트엔드 | Next.js 16 (App Router), React 19, TypeScript 5, Tailwind CSS 4 |
| 백엔드 | Java 21, Spring Boot 4.1, Spring Data JPA, Spring Security + JWT(jjwt 0.12), Bean Validation, Lombok, Gradle |
| 데이터베이스 | PostgreSQL (실행), H2 메모리 DB (테스트 전용, PostgreSQL 호환 모드) |
| AI 수요 예측 | Python, PyTorch (PatchTST · DLinear · LSTM 등 비교), LightGBM, pandas, SQLAlchemy |

## 실행 방법

### 1. PostgreSQL
`logistics` 데이터베이스를 만든다. (사용자 `postgres`, 포트 5432)
```sql
CREATE DATABASE logistics;
```
테이블은 서버가 처음 켜질 때 엔티티에 맞춰 자동으로 만든다 (`ddl-auto: update`).

### 2. 백엔드 (http://localhost:8080)
```bash
cd backend
cp .env.example .env      # 값을 채운다 (아래 "환경변수" 참고). .env 는 git 에 올라가지 않는다
./gradlew bootRun         # Windows: gradlew.bat bootRun
```
IntelliJ 로 실행해도 된다: `backend` 폴더를 열고 `BackendApplication` 실행. 이때 Run Configuration 의 **Working directory 는 `backend` 폴더**여야 `.env` 를 읽는다.

처음 실행하면 자동으로 만들어지는 것
- 관리자 계정 (`ADMIN_EMAIL` / `ADMIN_PASSWORD`)
- 카테고리 31개(장보기·패션·리빙·뷰티 등), 상품 93개(할인 상품 포함), 물류센터 3곳(서울·경기·부산)과 재고 (이미 DB 가 있으면 없는 카테고리·상품만 추가)
- `PIXABAY_API_KEY` 가 있으면 사진이 없는 상품에 Pixabay 사진을 자동으로 넣는다 (요청 사이 0.7초씩 쉬어서 처음엔 30초 정도 걸린다)
- 샘플 주문 8건 (`orders` 가 비어 있을 때만. 샘플 고객은 로그인할 수 없으니 화면 확인은 직접 회원가입해서 한다)

### 3. 프론트엔드 (http://localhost:3000)
```bash
cd frontend
npm install
cp .env.example .env.local   # 백엔드 주소가 기본값(http://localhost:8080)이면 생략 가능
npm run dev
```

### 4. AI 수요 예측 (선택)
```powershell
cd ai
python -m venv .venv
.venv\Scripts\activate
pip install -r requirements.txt
python src/make_shop_history.py --train "DACON train.csv 경로"   # (처음 한 번) 시연용 과거 판매 기록
$env:DB_PASSWORD = "backend/.env 의 값"
python src/predict_daily.py            # 상품 × 14일 예측을 demand_forecasts 에 저장
```
- 과거 판매 기록은 백엔드를 `--app.demo-history.file=../ai/data/processed/shop_history.csv` 인자로 한 번 실행하면 최근 90일 주문(배송완료)으로 들어간다. 다시 실행하면 어제까지 빈 날만 채운다 (DACON 판매 패턴을 쇼핑몰 규모로 줄인 것, 지금 재고는 그대로)
- 그 뒤 관리자 화면 `/admin/forecast` 에서 확인한다. 화면의 [예측 다시 실행] 버튼을 쓰려면 백엔드가 가상환경 파이썬을 쓰도록 설정한다 (매일 새벽 자동 실행은 `--app.forecast.scheduler.enabled=true`).
```powershell
cd backend
$env:APP_FORECAST_PYTHON = "C:\logistics\ai\.venv\Scripts\python.exe"   # 이 터미널에서만 유효
.\gradlew.bat bootRun
```
  실행 인자 `--app.forecast.python=../ai/.venv/Scripts/python.exe` 로 넣어도 같다.
자세한 내용은 [`ai/README.md`](ai/README.md).

### 5. 테스트
```bash
cd backend && ./gradlew test              # 전체 테스트 (H2 사용, PostgreSQL 없어도 됨)
cd frontend && npm run lint && npm run build
```

시연 순서는 [`docs/DEMO.md`](docs/DEMO.md), EC2 서버 배포는 [`docs/DEPLOY.md`](docs/DEPLOY.md) 를 보면 된다.

## 환경변수

비밀번호·키는 코드에 쓰지 않고 모두 환경변수로 받는다.

| 위치 | 이름 | 설명 |
|---|---|---|
| `backend/.env` | `DB_PASSWORD` | PostgreSQL `postgres` 계정 비밀번호 |
| | `JWT_SECRET` | 로그인 토큰 서명 키 (32자 이상의 임의 문자열) |
| | `ADMIN_EMAIL`, `ADMIN_PASSWORD` | 서버 시작 시 만들 관리자 계정 (비우면 만들지 않음, 이미 있으면 건너뜀) |
| | `PIXABAY_API_KEY` | 상품 사진 검색 키 ([pixabay.com/api/docs](https://pixabay.com/api/docs/) 에서 무료 발급). 비우면 사진 검색만 꺼지고 서버는 정상 실행. 백엔드에서만 쓰므로 프론트에는 넣지 않는다 |
| `frontend/.env.local` | `NEXT_PUBLIC_API_URL` | 백엔드 주소 (기본 `http://localhost:8080`) |

- 백엔드는 `http://localhost:3000` 에서 오는 요청만 허용한다 (CORS, `SecurityConfig`).
- 관리자가 올린 상품 사진은 `backend/uploads/` 에 저장되고 `/uploads/**` 주소로 제공된다 (git 에 올리지 않음).

## 화면 주소

| 고객 | 관리자 |
|---|---|
| `/` 홈 (특가 · 베스트 · 세일 · 신상품) | `/admin` 대시보드 (`?tab=analytics` 매출·통계, `?tab=users` 회원) |
| `/products` (`?categoryId=` `?keyword=` `?sort=BEST` `?sale=1`), `/products/{id}` | `/admin/orders` 주문 (`?tab=shipments` 배송) |
| `/login`, `/signup`, `/cart`, `/checkout` | `/admin/products` 상품 (`?tab=inventory` 재고) |
| `/tracking/{주문번호}` 배송 조회 | `/admin/forecast` AI 수요 예측 |
| `/mypage` (orders, shipments, cancellations, returns, restock-alerts, profile, addresses) | |
| `/ai` AI 도우미 | |

## 문서
- [`docs/API.md`](docs/API.md) — REST API 목록과 요청·응답 예시
- [`docs/ERD.md`](docs/ERD.md) — 테이블 관계와 재고가 움직이는 시점
- [`docs/DEMO.md`](docs/DEMO.md) — 시연 순서와 코드 점검 결과
- [`docs/AI_FORECAST.md`](docs/AI_FORECAST.md) — AI 수요 예측 설계 · 실험 결과 · 연결 방법
- [`docs/api-wishlist.md`](docs/api-wishlist.md) — 화면별로 필요한 데이터와 API
- [`docs/history/`](docs/history/) — 단계별 작업 기록 (PLAN, PLAN-POLISH)
