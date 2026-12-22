# 배포 (GSM SV VM 한 대)

Spring, MySQL, Redis를 한 VM에 docker compose로 올린다. 아직 GSM SV에서 직접 돌려 보지는 않았다(초안).

## 준비
1. GSM SV에서 VM을 만든다. Ubuntu 22.04, small(2 vCPU, 4GB) 이상.
2. SSH로 접속한다: `ssh ubuntu@ssh.gsmsv.site -p <SSH 포트>`. 초기 비밀번호는 바꾸거나 SSH Key를 등록한다.
3. Docker를 설치한다 (GSM SV 문서의 "Docker 사용시 주의사항"을 먼저 본다).
   ```
   curl -fsSL https://get.docker.com | sudo sh
   sudo usermod -aG docker ubuntu   # 다시 접속하면 sudo 없이 쓴다
   ```

## 실행
```
git clone https://github.com/Idea-Festival-somateam/OWN-server.git && cd OWN-server
cp .env.example .env && nano .env     # 비밀번호, JWT 키, 메일 등을 채운다
docker compose up -d --build
docker compose logs -f app            # "Started OwnApplication"이 보이면 된다
```
- JWT 키 만들기와 형식은 `.env.example`에 적혀 있다.
- 처음에 DB가 비어 있으면 `db/schema.sql`이 자동으로 실행된다. 이미 데이터가 있는 DB에는 `db/changes/`의 SQL을 날짜 순서로 직접 실행한다.
- 밖으로 열리는 것은 VM의 80번(Spring)뿐이다. 접속 주소는 `http://ssh.gsmsv.site:<HTTP 포트>`다. MySQL과 Redis는 열지 않는다.

## 확인
```
curl -i http://localhost/v1/auth/login   # 서버가 응답하면 된다(로그인 전이라 오류 응답이어도 서버는 살아 있다)
docker compose ps
```

## 운영
- 업데이트: `git pull && docker compose up -d --build`
- 백업(만료·삭제에 대비): `docker compose exec -T mysql sh -c 'mysqldump -uroot -p"$MYSQL_ROOT_PASSWORD" own' > backup-$(date +%F).sql`. VM 밖(내 PC 등)으로 가져다 둔다.
- 만료: 일반 계정 VM은 30일 뒤 삭제된다. 만료 15일 전부터 인스턴스 상세 페이지에서 연장한다.
- 메모리: 서버 힙은 컨테이너 메모리의 50%로 제한했다(`JAVA_OPTS`).

## 알려진 한계
- 접속 주소가 HTTP다. 모바일 앱이 HTTPS를 요구하면 HTTPS 방법을 따로 정해야 한다(GSM SV 도메인 확인 필요).
- 채팅(Nest) 서버는 포함하지 않았다.
- 이미지 빌드와 실행은 Docker가 없는 환경에서 만들어서 아직 확인하지 못했다. compose 파일 문법만 검사했다.
- 로그인 속도 제한은 사용자 IP로 센다(`LoginController`). GSM SV는 VM 앞에서 NAT를 쓰므로, 서버에 모든 사용자가 같은 IP(게이트웨이)로 보일 수 있다.
  그러면 여러 사람이 같이 쓸 때 속도 제한(429)에 쉽게 걸린다. 배포 뒤 로그인이 이상하게 막히면 `docker compose logs app`에서 사용자 IP가 어떻게 찍히는지 본다.
  앞에 프록시를 두면 `.env`의 `TRUSTED_PROXIES`에 그 주소를 넣는다.
