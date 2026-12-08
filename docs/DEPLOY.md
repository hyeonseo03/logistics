# EC2 한 대에 배포하기

다른 컴퓨터에서 `http://서버IP` 로 접속할 수 있게 EC2 한 대에 DB · 백엔드 · 프론트를 모두 올린다.

## 0. 전체 모양

```
브라우저 ──► :80 Nginx ──► :3000 Next.js (프론트) ──► :8080 Spring Boot (백엔드) ──► :5432 PostgreSQL
                                │  /api/** , /uploads/** 는 Next.js 서버가 백엔드로 넘겨준다 (next.config.ts rewrites)
```

- 브라우저는 **80번(Nginx) 하나로만** 접속한다. 3000 · 8080 · 5432 는 서버 안에서만 쓰고 밖으로 열지 않는다
- 프론트는 `NEXT_PUBLIC_API_URL` 을 **빈 값**으로 빌드한다 → `"/api/..."`, `"/uploads/..."` 상대 경로로 호출
- 백엔드 CORS 허용 주소(`CORS_ALLOWED_ORIGINS`)에 **`http://서버IP` 를 꼭 넣는다**.
  Next.js 가 넘겨줄 때도 브라우저의 `Origin: http://서버IP` 가 그대로 가서, 안 넣으면 로그인 같은 POST 요청이 403 으로 막힌다

아래 예시는 서버 IP 를 `13.125.0.10` 으로 쓴다. 자기 서버 IP 로 바꿔서 입력한다.

## 1. EC2 만들기

| 항목 | 값 |
|---|---|
| OS | Ubuntu 24.04 LTS |
| 크기 | **t3.small 이상** (메모리 2GB). t3.micro(1GB)는 `npm run build` 중에 멈출 수 있다 → 아래 스왑 필수 |
| 디스크 | 20GB 이상 (AI 예측까지 쓰면 30GB) |
| 보안 그룹 (인바운드) | 22 (SSH, **내 IP 만**), 80 (HTTP, 0.0.0.0/0). 3000 · 8080 · 5432 는 열지 않는다 |
| 키 페어 | `.pem` 파일은 저장소 밖에 보관 (`.gitignore` 에 `*.pem` 있음) |

> 서버를 껐다 켜면 공인 IP 가 바뀐다. 계속 같은 주소로 쓰려면 **탄력적 IP(Elastic IP)** 를 붙인다.
> IP 가 바뀌면 `backend/.env` 의 `CORS_ALLOWED_ORIGINS` 만 고치고 백엔드를 재시작하면 된다 (프론트는 다시 빌드할 필요 없음).

접속:
```bash
ssh -i logistics-key.pem ubuntu@13.125.0.10
```

## 2. 프로그램 설치

```bash
sudo apt update && sudo apt upgrade -y

# Java 21, PostgreSQL, Nginx, Git
sudo apt install -y openjdk-21-jdk postgresql nginx git

# Node.js 22 (Next.js 16 은 20.9 이상 필요)
curl -fsSL https://deb.nodesource.com/setup_22.x | sudo -E bash -
sudo apt install -y nodejs

java -version && node -v && psql --version

# 스왑 2GB (메모리가 작을 때 빌드가 멈추지 않게)
sudo fallocate -l 2G /swapfile && sudo chmod 600 /swapfile
sudo mkswap /swapfile && sudo swapon /swapfile
echo '/swapfile none swap sw 0 0' | sudo tee -a /etc/fstab
```

## 3. 코드 받기

```bash
cd ~
git clone https://github.com/<계정>/logistics.git
cd logistics
```

## 4. DB 만들기

```bash
sudo -u postgres psql
```
```sql
ALTER USER postgres PASSWORD '여기에-DB-비밀번호';
CREATE DATABASE logistics;
\q
```
테이블은 백엔드를 처음 실행할 때 자동으로 만들어진다 (`ddl-auto: update`). 관리자 계정 · 상품 · 재고 · 샘플 주문도 자동으로 들어간다.

## 5. 백엔드 `.env`

```bash
cd ~/logistics/backend
cp .env.example .env
nano .env
```
```properties
DB_PASSWORD=여기에-DB-비밀번호
JWT_SECRET=32자-이상-임의-문자열
ADMIN_EMAIL=admin@example.com
ADMIN_PASSWORD=관리자-비밀번호
PIXABAY_API_KEY=
CORS_ALLOWED_ORIGINS=http://localhost:3000,http://13.125.0.10
```
- `JWT_SECRET` 만들기: `openssl rand -base64 48`
- `.env` 는 git 에 올라가지 않는다. 서버에서만 만든다

## 6. 빌드

**백엔드** (jar 파일 하나로 만든다)
```bash
cd ~/logistics/backend
chmod +x gradlew
./gradlew bootJar -x test        # 테스트는 PC 에서 이미 통과한 상태로 올린다
ls build/libs/                   # backend-0.0.1-SNAPSHOT.jar 를 쓴다 (-plain.jar 는 실행 안 됨)
```

**프론트** (`NEXT_PUBLIC_API_URL` 을 빈 값으로 → 상대 경로)
```bash
cd ~/logistics/frontend
echo "NEXT_PUBLIC_API_URL=" > .env.local
npm ci
npm run build
```
- `NEXT_PUBLIC_...` 값과 `next.config.ts` 의 rewrites(`BACKEND_URL`)는 **빌드할 때 정해진다**. 바꾸면 다시 `npm run build`
- 백엔드가 같은 서버(8080)에 있으면 `BACKEND_URL` 은 안 넣어도 된다 (기본 `http://localhost:8080`)

## 7. 실행 (서버가 재부팅돼도 자동으로 켜지게 systemd 등록)

**백엔드** `/etc/systemd/system/logistics-backend.service`
```bash
sudo nano /etc/systemd/system/logistics-backend.service
```
```ini
[Unit]
Description=Logistics backend (Spring Boot)
After=network.target postgresql.service

[Service]
User=ubuntu
# backend 폴더에서 실행해야 .env, uploads/, ../ai 경로가 맞는다
WorkingDirectory=/home/ubuntu/logistics/backend
ExecStart=/usr/bin/java -jar build/libs/backend-0.0.1-SNAPSHOT.jar
Restart=always

[Install]
WantedBy=multi-user.target
```

**프론트** `/etc/systemd/system/logistics-frontend.service`
```bash
sudo nano /etc/systemd/system/logistics-frontend.service
```
```ini
[Unit]
Description=Logistics frontend (Next.js)
After=network.target logistics-backend.service

[Service]
User=ubuntu
WorkingDirectory=/home/ubuntu/logistics/frontend
Environment=PORT=3000
ExecStart=/usr/bin/npm start
Restart=always

[Install]
WantedBy=multi-user.target
```

```bash
sudo systemctl daemon-reload
sudo systemctl enable --now logistics-backend logistics-frontend

# 상태 · 로그 보기
systemctl status logistics-backend
journalctl -u logistics-backend -f       # 처음엔 상품 · 샘플 데이터를 만드느라 조금 걸린다
journalctl -u logistics-frontend -f

# 서버 안에서 확인
curl -s -o /dev/null -w "%{http_code}\n" http://localhost:8080/api/products   # 200
curl -s -o /dev/null -w "%{http_code}\n" http://localhost:3000/api/products   # 200 (Next.js 가 넘겨줌)
```

## 8. Nginx 로 80번 연결

```bash
sudo nano /etc/nginx/sites-available/logistics
```
```nginx
server {
    listen 80;
    server_name _;

    client_max_body_size 6m;        # 상품 사진 업로드 (백엔드 제한 5MB 보다 조금 크게)
    proxy_read_timeout 200s;        # [예측 다시 실행] 은 최대 3분 걸린다

    location / {
        proxy_pass http://127.0.0.1:3000;
        proxy_http_version 1.1;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
        proxy_set_header Upgrade $http_upgrade;
        proxy_set_header Connection "upgrade";
    }
}
```
```bash
sudo ln -s /etc/nginx/sites-available/logistics /etc/nginx/sites-enabled/
sudo rm /etc/nginx/sites-enabled/default
sudo nginx -t && sudo systemctl reload nginx
```

이제 다른 컴퓨터 브라우저에서 **`http://13.125.0.10`** 으로 접속한다.

## 9. 확인할 것

| 확인 | 기대 결과 |
|---|---|
| `http://서버IP` | 쇼핑몰 홈, 상품 사진이 보인다 (`/uploads/...` 도 Next.js 가 넘겨줌) |
| 회원가입 · 로그인 | 성공. 403 이면 `CORS_ALLOWED_ORIGINS` 에 `http://서버IP` 가 있는지 확인 |
| 관리자 로그인 → 상품 사진 업로드 | 성공. 413 이면 Nginx `client_max_body_size` 확인 |
| 브라우저 개발자 도구 Network | 요청 주소가 모두 `http://서버IP/api/...` (8080 이 보이면 `.env.local` 이 빈 값이 아닌 상태로 빌드된 것) |

## 10. 코드를 고친 뒤 다시 배포

```bash
cd ~/logistics && git pull
cd backend && ./gradlew bootJar -x test && sudo systemctl restart logistics-backend
cd ../frontend && npm ci && npm run build && sudo systemctl restart logistics-frontend
```

## 11. (선택) AI 수요 예측

관리자 [수요 예측] 화면의 [예측 다시 실행] 은 서버가 Python 을 실행한다. 쓰려면 서버에도 가상환경을 만든다.
```bash
sudo apt install -y python3-venv
cd ~/logistics/ai
python3 -m venv .venv
.venv/bin/pip install torch --index-url https://download.pytorch.org/whl/cpu   # GPU 없는 서버용 (용량이 훨씬 작다)
.venv/bin/pip install -r requirements.txt
```
`logistics-backend.service` 의 `[Service]` 에 한 줄 추가 후 재시작 (리눅스는 `Scripts/python.exe` 가 아니라 `bin/python`):
```ini
Environment=APP_FORECAST_PYTHON=/home/ubuntu/logistics/ai/.venv/bin/python
```
```bash
sudo systemctl daemon-reload && sudo systemctl restart logistics-backend
```
시연용 과거 판매 기록(`shop_history.csv`)은 DACON 데이터로 만드는 파일이라 git 에 없다. 필요하면 PC 에서 만든 파일을 `scp` 로 `ai/data/processed/` 에 올리고 [`DEMO.md`](DEMO.md) 순서를 따른다.

## 문제 해결

| 증상 | 원인 · 해결 |
|---|---|
| 로그인 · 주문 등 POST 가 403 | CORS. `backend/.env` 의 `CORS_ALLOWED_ORIGINS` 에 `http://서버IP` 추가 후 `sudo systemctl restart logistics-backend` |
| 화면은 뜨는데 데이터가 안 나옴 (500/502) | 백엔드가 아직 시작 중이거나 꺼짐 → `journalctl -u logistics-backend -n 100` |
| `npm run build` 가 `Killed` | 메모리 부족 → 2번의 스왑 설정 |
| [예측 다시 실행] 이 504 | Nginx `proxy_read_timeout` 확인 (Next.js 쪽은 `next.config.ts` 의 `proxyTimeout` 200초) |
| 서버 재시작 후 접속 안 됨 | 공인 IP 가 바뀜 → 탄력적 IP 사용, 또는 새 IP 로 `CORS_ALLOWED_ORIGINS` 수정 |
