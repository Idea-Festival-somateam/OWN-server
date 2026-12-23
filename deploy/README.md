# 배포 (GSM SV VM 한 대)

Spring, MySQL, Redis를 한 VM에 docker compose로 올린다. 2026-12-22에 GSM SV VM에서 실제로 올려서 확인했다.
(채팅 Nest 서버는 아래 "채팅 서버(Nest) 같이 올리기"를 본다.)

## 구성
| 파일 | 역할 |
|---|---|
| `Dockerfile` | Spring 이미지 (빌드용 + 실행용 두 단계) |
| `docker-compose.yml` | Spring, MySQL 8.4, Redis 7. 밖으로 열리는 것은 Spring의 80번뿐이다 |
| `.env.example` | 환경 변수 목록 (값은 비어 있다). 실제 값은 VM의 `.env`에만 둔다 |
| `deploy/gsmsv.override.yml` | GSM SV VM(2GB, MTU 1400) 전용 설정. VM에서 `docker-compose.override.yml`로 복사한다 |
| `deploy/backup.sh` | MySQL 백업 (압축, 14개 보관) |

## VM 만들기 (GSM SV)
1. `gsmsv.site`에서 VM을 만든다. Ubuntu 22.04. 사양은 **small(2 vCPU, 4GB) 이상을 권한다.** micro(1 vCPU, 2GB)로도 돌아가지만 빠듯하다 (서버 힙 512MB, 스왑 필요).
2. 인스턴스 상세 페이지의 SSH 포트와 초기 비밀번호로 접속한다: `ssh ubuntu@ssh.gsmsv.site -p <SSH 포트>`. 비밀번호는 바꾸거나 SSH Key를 등록한다 (GSM SV 문서 "SSH Key 등록").
3. Docker가 이미 설치되어 있는지 본다 (`docker --version`). 없으면 `curl -fsSL https://get.docker.com | sudo sh` 후 `sudo usermod -aG docker ubuntu`.
4. 메모리 2GB면 스왑을 만든다 (이미지를 처음 만들 때 메모리가 모자랄 수 있다).
   ```
   sudo fallocate -l 2G /swapfile && sudo chmod 600 /swapfile && sudo mkswap /swapfile && sudo swapon /swapfile
   echo "/swapfile none swap sw 0 0" | sudo tee -a /etc/fstab
   ```
5. 인스턴스 상세 페이지의 **HTTPS 탭**에서 도메인을 추가한다. 서브도메인 칸에는 `own-api`처럼 이름만 넣고(영문 소문자·숫자·하이픈), 내부 포트는 **80**으로 한다.
   만들어진 주소는 `https://own-api.https.gsmsv.site`처럼 `https.gsmsv.site` 아래에 생긴다 (`service.gsmsv.site`가 아니다). 인증서는 자동으로 붙는다.

## 코드 올리기
레포가 비공개라 VM에서 바로 `git clone`이 안 될 수 있다. 개발 PC에서 소스를 묶어 올리면 된다.
```
git archive origin/dev | ssh -p <SSH 포트> ubuntu@ssh.gsmsv.site 'mkdir -p ~/OWN-server && tar -x -C ~/OWN-server'
```
업데이트도 같은 방법으로 다시 올리고 아래 "업데이트"를 한다 (`.env`와 `docker-compose.override.yml`은 덮어쓰지 않는다).

## 설정
VM의 `~/OWN-server`에서:
```
cp .env.example .env && chmod 600 .env
cp deploy/gsmsv.override.yml docker-compose.override.yml
nano .env
```
`.env`에 채울 값:
- `MYSQL_PASSWORD`, `MYSQL_ROOT_PASSWORD`: `openssl rand -hex 16`으로 만든다.
- `INTERNAL_API_TOKEN`: `openssl rand -hex 32`. 비어 있으면 Nest용 내부 API가 모두 401이다 (서버는 뜬다).
- `JWT_PRIVATE_KEY`, `JWT_PUBLIC_KEY`, `JWT_KEY_ID`: `.env.example`의 방법대로 RSA 키쌍을 만든다. 비어 있으면 서버가 뜨지 않는다.
- `AWS_S3_BUCKET` 등: 사진 업로드. 비어 있으면 사진만 안 된다.
- `GEMINI_API_KEY`: AI 챗봇 추천. 비어 있으면 AI 추천만 `AI_UNAVAILABLE`이다.
- `ANTHROPIC_API_KEY`: Claude로 하는 댓글·단체 채팅 검사, 홍보 문구, 영상 등급. 비어 있으면 새 댓글이 `MODERATION_UNAVAILABLE`로 저장되지 않는다. 모델은 `CLAUDE_MODEL`로 바꾼다.
- `CORS_ALLOWED_ORIGINS`: 앱을 웹 브라우저로 띄울 때 그 주소를 쉼표로 적는다 (예: `http://localhost:8081`). 비어 있으면 웹에서만 안 된다. 채팅 서버에도 넘기려면 VM의 `docker-compose.override.yml`을 `deploy/gsmsv.override.yml`로 다시 복사한다.
- `SWAGGER_ENABLED`: API 문서(Swagger UI). 기본은 켜져 있고 `/swagger-ui.html`에서 본다. 끄려면 `false`.
- 메모리 2GB VM이면 `JAVA_OPTS=-Xms128m -Xmx512m -XX:+ExitOnOutOfMemoryError -Duser.timezone=Asia/Seoul`를 더한다 (기본은 컨테이너 메모리의 50%).
- **`TRUSTED_PROXIES='10\.0\.0\.\d+|127\.\d+\.\d+\.\d+'`**: GSM SV의 HTTPS 게이트웨이(`10.0.0.x`)가 `X-Forwarded-For`에 진짜 사용자 IP를 넣어 주고, 사용자가 보낸 값은 덮어쓴다. 이 값을 넣으면 서버가 사용자별 IP를 알아서
  로그인 속도 제한(IP 기준)이 사용자마다 따로 센다. 안 넣으면 모든 사용자가 게이트웨이 한 곳에서 오는 것으로 보여 여러 명이 쓰면 429에 쉽게 걸린다.

## 실행
```
cd ~/OWN-server
docker compose up -d --build
docker compose logs -f app        # "Started OwnApplication"이 보이면 된다
```
- 처음 DB가 비어 있으면 `db/schema.sql`이 자동으로 실행된다. 이미 데이터가 있는 DB에는 `db/changes/`의 SQL을 날짜 순서로, 아직 안 한 것만 직접 실행한다.
- 첫 빌드는 느리다 (1 vCPU에서 10분 안팎).

## 확인
```
curl -i http://localhost/v1/posts                                  # VM 안에서. 200
curl -i https://own-api.https.gsmsv.site/v1/posts                  # 바깥에서. 200
curl -s -X POST -H 'Content-Type: application/json' -d '{"nickname":"nobody","password":"wrongpass1"}' https://own-api.https.gsmsv.site/v1/auth/login   # 401 LOGIN_FAILED
```

## 채팅 서버(Nest) 같이 올리기
OWN-chat-server를 같은 VM에 올린다. 같은 MySQL(`own`), Redis, Spring 내부 API를 쓴다. 2026-12-22에 이 방법으로 올려서 확인했다.
1. 소스를 올린다 (Dockerfile은 OWN-chat-server `dev`에 있다):
   ```
   git archive origin/dev | ssh -p <SSH 포트> ubuntu@ssh.gsmsv.site 'rm -rf ~/OWN-chat-server && mkdir -p ~/OWN-chat-server && tar -x -C ~/OWN-chat-server'
   ```
2. `deploy/gsmsv.override.yml`의 `chat` 서비스가 `docker-compose.override.yml`에 들어 있어야 한다 (이미 복사했다면 그 파일에 `chat` 부분을 더한다).
3. 채팅 테이블을 만든다 (처음 한 번. 이미 있으면 `db/changes/`의 새 SQL만):
   ```
   docker compose exec -T mysql sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" own' < ~/OWN-chat-server/db/schema.sql
   ```
4. `docker compose build chat && docker compose up -d chat` (첫 빌드 몇 분).
5. 인스턴스 상세 페이지의 **HTTPS 탭**에서 도메인을 하나 더 만든다. 서브도메인 `own-chat`, 내부 포트 **3000**. 웹소켓도 이 게이트웨이를 통과한다.
6. 확인: `curl -i https://own-chat.https.gsmsv.site/v1/chat/rooms` 는 401, Socket.IO는 네임스페이스 `/chat`에 `auth: { token: accessToken }`으로 연결한다.

메모리 2GB에서 Spring과 채팅을 같이 올리면 약 770MB를 쓴다.

## 자동 배포 (CI/CD)
브랜치 규칙: **개발은 `dev`, 배포는 `main`이다.** 기능 브랜치 → PR → `dev`(CI가 빌드·테스트) → 배포할 때 `dev`를 `main`으로 PR 머지 → GitHub Actions가 VM에 자동 배포한다.
- `.github/workflows/ci.yml`: PR과 `dev` push마다 `./gradlew build`(전체 테스트).
- `.github/workflows/deploy.yml`: `main` push(또는 Actions 탭에서 수동 실행)하면 소스를 묶어 VM에 올리고 `deploy/remote-deploy.sh`를 돌린다. 연결이 끊겨도 VM에서 계속 돌고, 끝날 때까지 로그를 가져와 성공·실패를 알린다.
- `deploy/remote-deploy.sh`: 백업 → 이전 이미지 보관 → 빌드 → **새 DB 변경 SQL 실행** → 재시작 → 응답 확인. 확인이 안 되면 이전 이미지로 되돌린다 (이미 실행한 DB 변경은 되돌리지 않는다).
- 이미 실행한 변경 SQL은 VM의 `~/.own-applied-migrations`에 적힌다. 새 `db/changes/*.sql`은 배포할 때 자동으로 실행되니, **되돌릴 수 없는 변경(칸·테이블 삭제)은 PR 설명에 적고 백업이 되어 있는지 확인한 뒤 `main`에 머지한다.**
- 필요한 GitHub 시크릿: `VM_HOST`, `VM_PORT`, `VM_USER`, `VM_SSH_KEY`(배포 전용 키), `VM_KNOWN_HOSTS`. 키는 VM의 `~/.ssh/authorized_keys`에 공개 키를 등록한다. 시크릿은 코드에 넣지 않는다 (이 저장소는 공개다).
- 서버와 채팅 서버가 같은 VM을 쓰므로 배포는 한 번에 하나씩 순서대로 돈다.

## 업데이트

```
cd ~/OWN-server && bash deploy/remote-deploy.sh   # 손으로 할 때. 보통은 main에 머지하면 자동으로 된다
```
DB 구조가 바뀐 PR이면 먼저 `db/changes/`의 새 SQL을 실행한다 (`docker compose exec -T mysql sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" own' < db/changes/파일.sql`). 그 전에 백업한다.

## 백업
```
~/OWN-server/deploy/backup.sh           # 바로 한 번
crontab -e                              # 매일 자동: 0 18 * * * /home/ubuntu/OWN-server/deploy/backup.sh >> /home/ubuntu/backups/backup.log 2>&1
```
- `~/backups`에 `own-날짜.sql.gz`로 쌓이고 14개만 남긴다. GSM SV VM의 서버 시간은 UTC라서 18:00 UTC가 한국 새벽 3시다.
- 복원: `gunzip -c ~/backups/own-날짜.sql.gz | docker compose exec -T mysql sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" own'`
- **백업은 같은 VM 안에 있다.** VM이 삭제되면 같이 사라진다. 중요한 데이터가 생기면 `scp`로 VM 밖에도 받아 둔다.

## 문제 해결
- **컨테이너 안 내려받기가 멈추거나 10초 제한에 걸린다** (Gradle 등): VM의 eth0 MTU(1400)와 Docker 네트워크(1500)가 달라서다. `deploy/gsmsv.override.yml`을 쓰면 된다 (빌드는 host 네트워크, 컨테이너 네트워크는 MTU 1400).
- **서버가 `UnknownHostException: mysql`이나 `Communications link failure`로 계속 재시작한다**: Docker 내부 이름 조회가 깨진 것이다. `docker compose up -d --force-recreate`로 컨테이너를 다시 만들면 된다. DB 데이터는 볼륨에 있어서 지워지지 않는다.
- **서버가 안 뜨고 JWT 오류**: `.env`의 키가 PKCS#8(`BEGIN PRIVATE KEY`)인지, 본문이 한 줄(줄바꿈은 글자 그대로 `\n`)인지 본다.
- **메모리 부족으로 죽는다**: `docker compose logs app`과 `free -h`를 본다. VM을 small(4GB)로 늘리거나 `JAVA_OPTS`의 힙을 줄인다.

## 한계와 주의
- **VM은 30일 뒤 자동 삭제된다.** 만료 15일 전부터 인스턴스 상세 페이지에서 연장한다. 일반 계정(USER) 기준이다.
- 채팅 서버는 위 "채팅 서버(Nest) 같이 올리기"로 올린다.
- 비밀값(`.env`, 키, 토큰)은 레포에 올리지 않는다. 대화나 이슈에도 붙이지 않는다.
