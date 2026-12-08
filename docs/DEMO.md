# 시연 순서 (DEMO)

> 고객 화면과 관리자 화면을 오가므로 **브라우저 창 2개**를 쓰면 편하다.
> 예) 일반 창 = 고객, 시크릿 창 = 관리자 (로그인 정보는 브라우저별 localStorage 에 저장된다)

## 준비
1. PostgreSQL 실행, `logistics` 데이터베이스 생성
2. 백엔드 실행 (`backend/.env` 에 `DB_PASSWORD`, `JWT_SECRET`, `ADMIN_EMAIL`, `ADMIN_PASSWORD`) → http://localhost:8080
   - 처음 실행하면 관리자 계정, 카테고리 31개·상품 93개·물류센터 3곳·재고, 샘플 주문 8건이 자동으로 만들어진다
3. 프론트 실행 (`npm run dev`) → http://localhost:3000
4. 시연할 상품: **콜드브루 원액 1L** (서울 물류센터 재고, 서울 주소로 주문하면 당일 출고)
   - 관리자 창에서 `/admin/products?tab=inventory` (상품·재고 → 재고 탭) 를 열어 콜드브루의 서울 물류센터 "현재 / 예약" 숫자를 미리 적어 둔다

## 시연 순서

| # | 누가 | 화면 (주소) | 할 일 | 확인할 것 |
|---|---|---|---|---|
| 1 | 고객 | `/` → [회원가입] | 이메일·비밀번호(확인)·이름·전화번호 입력 → [가입하기] | 형식이 틀리면 칸 아래 빨간 안내, 같은 이메일이면 "이미 가입된 이메일입니다." / 가입 즉시 자동 로그인, 헤더에 "이름님 · 로그아웃" |
| 2 | 고객 | [로그아웃] → [장바구니] 클릭 | 로그인 안 된 상태로 장바구니 누르기 | `/login?redirect=%2Fcart` 로 이동 → 로그인하면 **장바구니로 돌아옴** |
| 3 | 고객 | `/` → 카테고리 [커피·차] → 콜드브루 | 홈 배너·카테고리·오늘의 특가·지금 많이 팔리는 상품 확인 후 상품 상세 | 재고 배지, "당일 출고", "오늘/내일(요일) 도착 예정", 사진이 없으면 카테고리 일러스트 |
| 4 | 고객 | 상품 상세 → [장바구니 담기] (수량 2) → `/cart` | 수량 바꾸기, 선택/해제 | 헤더 장바구니 숫자, 결제 예정 금액·배송비(3만원 이상 무료) |
| 5 | 고객 | `/cart` → [주문하기] → `/checkout` | 주소 `서울시 강남구 테헤란로 1` → [결제하기] | "주문이 완료되었습니다", 주문 번호 / 관리자 재고 화면에서 **예약 +2** (현재는 그대로) |
| 6 | 관리자 | `/login` (관리자 계정) → `/admin/orders` | 방금 주문에 [포장 시작] → [출고 처리] | 초록 알림 + 목록 즉시 새로고침, 운송장 번호 발급 / 재고 화면: **현재 -2, 예약 -2** |
| 7 | 고객 | `/tracking/{주문번호}` (주문 완료 화면의 [배송 조회]) | 배송 조회 | 4단계 타임라인 "출고", 도착 예상 시각 + 구간별(고속도로·캠프·집 앞) 설명 |
| 8 | 고객 | `/mypage/orders` | [취소(회수 요청)] → 확인 창 문구 읽기 → 확인 | "이미 출고되어 … 회수합니다" 안내, 상태 "회수중", `/mypage/returns` 에 회수중 내역 |
| 9 | 관리자 | `/admin/orders` → 필터 [회수중] | [회수 완료] → 확인 | 상태 "회수완료", "환불됨" 표시 |
| 10 | 관리자 | `/admin/products?tab=inventory` (상품·재고 → 재고 탭) | 콜드브루 서울 칸 확인 | **현재재고가 처음 숫자로 복구** (출고로 빠진 2개가 돌아옴), 대시보드·통계의 회수 건수 증가 |
| 11 | 고객 | `/ai` | "내 주문 어디쯤이야?", "지금 취소하면 어떻게 돼?", "감귤 있어?" | 최근 주문 상태(회수완료), 취소 안내, 상품 검색 결과 링크 |

추가로 보여주면 좋은 것
- 일반 회원으로 `/admin` 주소에 들어가기 → "권한이 없습니다" 안내 후 2초 뒤 홈
- 관리자 `/admin/products` → [수정] → [사진 고르기] → 미리보기 → [수정 저장] → 상품 목록·장바구니·주문 내역에 사진 반영
  (gif 나 5MB 넘는 파일은 "jpg, png, webp … 5MB 이하" 안내)
- 관리자 `/admin/products?tab=inventory` (상품·재고 → 재고 탭) → 칸의 [조정] 으로 재고 0 → 고객 상품 상세에 "품절" + [재입고 알림 신청] → `/mypage/restock-alerts`
- 출고 **전**에 취소하면 즉시 취소 + 예약 재고만 풀림 (`/mypage/cancellations`)

## AI 수요 예측 시연

> 상품별로 앞으로 14일 판매량을 AI 가 예측 → 재고와 비교해 **품절 예상일 · 보충 추천 수량**을 보여준다 ([`AI_FORECAST.md`](AI_FORECAST.md))
> 쇼핑몰에는 주문 기록이 거의 없어서, 시연 전에 **최근 90일치 과거 주문**을 만들어 둔다.
> 판매 패턴은 DACON 대회 데이터(`train.csv`)에서 빌려 오고 수량은 쇼핑몰 규모(상품당 하루 0.3~2.5개)로 줄인다. 대회 데이터는 git 에 올리지 않는다

준비 (처음 한 번)
```powershell
cd ai
python -m venv .venv
.venv\Scripts\activate
pip install -r requirements.txt
# DACON train.csv → 쇼핑몰 규모 판매 기록 (ai/data/processed/shop_history.csv, git 제외)
python src/make_shop_history.py --train "DACON train.csv 경로"
```
백엔드를 한 번 이렇게 실행하면 과거 주문(배송완료, 약 1,500건)이 만들어진다. 이미 만들었으면 마지막 날 다음 날부터 어제까지 빈 날만 채운다 (**시연 당일 이 명령으로 한 번 실행 → 예측 실행** 순서로 하면 최근 판매가 끊기지 않는다). 지금 재고 숫자는 바뀌지 않는다
```powershell
cd backend
.\gradlew.bat bootRun --args="--app.demo-history.file=../ai/data/processed/shop_history.csv"
```

| # | 화면 / 명령 | 할 일 | 확인할 것 |
|---|---|---|---|
| 1 | 터미널 `backend` | 백엔드 실행 (`gradlew.bat bootRun`) | 서버가 켜지며 `demand_forecasts` 테이블이 만들어진다 |
| 2 | 터미널 `ai` (가상환경 켠 상태) | `$env:DB_PASSWORD = "backend/.env 의 값"` → `python src/predict_daily.py` | 상품별 14일 예상 판매 합계가 출력되고 마지막 줄 "demand_forecasts 에 N행 저장" |
| 3 | `/login` (관리자 계정) | 관리자 로그인 → `/admin` 대시보드 | **"품절 위험 상품 (AI 예측) N개"** 카드 → 누르면 수요 예측 화면. 통계 화면에도 최근 판매가 보인다 |
| 4 | `/admin/forecast` (메뉴 [수요 예측]) | 기준일 · 모델 이름(`patchtst`), 위험 / 주의 / 여유 카드, 상태 필터 확인 | 화면의 모델 이름이 `patchtst` 로 보인다. 표가 위험 → 주의 → 여유 순, 품절 예상일 `D-3 (12/6)`, 보충 추천 수량 |
| 5 | `/admin/forecast` | **위험(빨강)** 상품 한 줄 클릭 | 아래 그래프: 최근 28일 실제 판매(회색) + 앞으로 14일 예측(파랑), 사이에 빨간 "오늘" 선. 막대에 마우스를 올리면 숫자 |
| 6 | `/admin/products?tab=inventory` (상품·재고 → 재고 탭) | 그 상품의 물류센터 칸 [조정] → 표의 **보충 추천 수량 이상** 늘려서 저장 | 판매 가능 재고 증가 |
| 7 | `/admin/forecast` 새로고침 | 같은 상품 찾기 (필터 [전체]) | 상태가 **위험 → 여유**(또는 주의)로 바뀌고 보충 추천이 0 (`-`). 예측은 그대로, 재고만 바뀌어도 매번 다시 계산된다 |

추가로 보여주면 좋은 것
- [예측 다시 실행] 버튼: 서버가 Python 을 직접 실행 (최대 3분). 백엔드가 가상환경 파이썬을 쓰도록 설정해야 한다:
  ```powershell
  cd backend
  $env:APP_FORECAST_PYTHON = "C:\logistics\ai\.venv\Scripts\python.exe"
  .\gradlew.bat bootRun
  ```
  (또는 실행 인자 `--app.forecast.python=../ai/.venv/Scripts/python.exe`)
- 과거 주문 없이 해 보려면 `python src/predict_daily.py --demo` (기록이 부족한 상품에 대회 패턴을 원래 규모 그대로 빌려 써서 숫자가 크게 나온다)
- 매일 새벽 3시 자동 실행: `app.forecast.scheduler.enabled: true`
- 예측을 한 번도 안 돌렸으면 "아직 예측 결과가 없습니다" 안내 (에러 아님)

---

## 코드 점검 결과 (2026-10-23)

각 단계가 어떤 화면 코드 → 어떤 API → 어떤 백엔드 코드로 이어지는지 따라가며 확인했다.
같은 순서를 백엔드 테스트 **`backend/src/test/java/com/logistics/backend/DemoScenarioTest.java`** 가 HTTP 요청으로 그대로 재현하고, 통과한다.

| # | 프론트 (화면 → `lib/api.ts`) | 백엔드 API → 서비스 | 테스트에서 확인한 값 |
|---|---|---|---|
| 1 회원가입 | `components/common/SignupForm.tsx` → `signup()` → `login()` | `POST /api/auth/signup` → `AuthService.signup` | 201, `users` 에 저장(BCrypt), 동시 가입은 `SignupTest` |
| 2 로그인 | `LoginForm.tsx` → `login()` (토큰 저장) / `RequireLogin.tsx` 가 `?redirect=` 처리 | `POST /api/auth/login`, `GET /api/auth/me` | 토큰으로 내 정보 조회 |
| 3 상품 보기 | `ProductBrowser.tsx`, `ProductDetail.tsx` → `getProducts()`, `getProduct()` | `GET /api/products(/{id})`, `/inventories` | 재고 합계 = 처음 재고 |
| 4 장바구니 | `ProductDetail` → `CartContext.addItem()` → `addCartItem()` / `/cart` → `getCart()` | `POST /api/cart/items`, `GET /api/cart` → `CartService` | 수량 2, 상품금액 30,000원, 배송비 0 |
| 5 주문 | `app/(shop)/checkout/page.tsx` → `createOrder({ productIds })` | `POST /api/orders` → `OrderService.createOrder` → `InventoryService.reserve` | `ORDERED`, `PAID`, 예약 +2, 장바구니에서 빠짐 |
| 6 출고 처리 | `components/admin/panels/OrdersPanel.tsx` → `updateOrderStatus()` | `PATCH /api/admin/orders/{id}/status` → `OrderTransitionService` (`SHIPPED` 에서 `InventoryService.ship`) | 운송장 발급, 현재 -2·예약 -2 |
| 7 배송 조회 | `ShipmentTracking.tsx` → `getTracking()` | `GET /api/orders/{id}/tracking` → `ShipmentService` + `RuleBasedEtaService` | 상태 `SHIPPED`, ETA 메시지 |
| 8 고객 취소(회수) | `OrderList.tsx` → `cancelOrder()` (버튼 문구는 `cancelInfo.type`) | `POST /api/orders/{id}/cancel` → `OrderCancelFacade` → `RETURNING` + `returns` 생성 | `RETURN_REQUESTED`, 회수 내역 `IN_PROGRESS` |
| 9 회수 완료 | `components/admin/panels/OrdersPanel.tsx` [회수 완료] → `updateOrderStatus(id, "RETURNED")` | 같은 API → `RETURNED` 에서 `InventoryService.restock` + 환불 | `RETURNED`, `REFUNDED` |
| 10 재고 복구 | `components/admin/panels/InventoryPanel.tsx` → `getInventoryTable()` | `GET /api/admin/inventories` | 현재재고 = 처음 재고, 예약 0, 회수 내역 `COMPLETED` |
| 11 AI 도우미 | `components/ai/ChatWindow.tsx` → `askAi()` | `POST /api/assistant/chat` → `KeywordAssistantService` | `ORDER_STATUS`(최근 주문 = 회수완료), `PRODUCT_SEARCH` |

점검하면서 고친 것
- `lib/api.ts`: 401 응답이면 무조건 로그인 토큰을 지우던 것을, **토큰이 잘못된 경우(`INVALID_TOKEN`)에만** 지우도록 수정
  (전에는 "내 정보 관리"에서 비밀번호를 틀리거나 로그인 상태에서 다른 계정 로그인에 실패하면 로그아웃되어 버렸다)

확인하지 못한 것
- 실제 PostgreSQL + 브라우저로 화면을 눌러 보는 확인은 하지 못했다 (작업 환경에 `backend/.env` 의 DB 비밀번호가 없음).
  대신 백엔드는 H2 로 전체 테스트, 프론트는 `tsc`·`lint`·`next build`(프로덕션 빌드)로 확인했다.
