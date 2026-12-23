# OWN Spring 서버

OWN(운동 메이트) Spring 메인 서버. Java 21, Spring Boot 4.2, Gradle 9.9 (Groovy), 패키지 `com.example.own`.

## 처음 받았을 때

1. JDK 21이 필요하다 (`build.gradle`의 toolchain). 없으면 IntelliJ의 Project Structure > SDK에서 21을 받는다. IntelliJ에서 열면 Gradle이 의존성을 받는다.
2. 공통 문서(own-docs)를 `docs/`에 붙인다. GitHub에 own-docs를 올린 뒤:

   ```bash
   git submodule add <own-docs 주소> docs
   ```

   이미 붙어 있는 레포를 받을 때는 `git clone --recurse-submodules <주소>` 또는 `git submodule update --init`.
3. 테스트: `./gradlew test` (PowerShell은 `.\gradlew.bat test`). MySQL·Redis 없이 H2로 돈다. Redis 스크립트 테스트는 Redis를 켜고 `./gradlew redisTest`로 따로 돌린다.

## 실행

```bash
DB_URL=jdbc:mysql://localhost:3306/own DB_USERNAME=own DB_PASSWORD=... \
REDIS_HOST=localhost JPA_DDL_AUTO=update ./gradlew bootRun
```

| 환경 변수 | 기본값 | 뜻 |
| --- | --- | --- |
| `DB_URL` | `jdbc:mysql://localhost:3306/own` | MySQL 주소 |
| `DB_USERNAME` | `own` | DB 사용자 |
| `DB_PASSWORD` | (없음) | DB 비밀번호 |
| `JPA_DDL_AUTO` | `validate` | 로컬에서 테이블을 자동으로 만들려면 `update` |
| `REDIS_HOST`, `REDIS_PORT` | `localhost`, `6379` | Redis |
| `PORT` | `8080` | 서버 포트 |
| `JWT_PRIVATE_KEY` | (없음, 필수) | JWT 서명용 RSA 개인 키 PEM (PKCS#8). Spring에만 둔다 |
| `JWT_PUBLIC_KEY` | (없음, 필수) | JWT 검증용 RSA 공개 키 PEM. Nest도 같은 값 |
| `JWT_KEY_ID` | (없음, 필수) | 토큰 헤더 kid. Nest도 같은 값 |
| `INTERNAL_API_TOKEN` | (없음) | Nest가 내부 API(`/internal/**`)를 부를 때 `X-Internal-Token` 헤더로 보내는 비밀 값. Nest도 같은 값. 없으면 서버는 뜨지만 내부 API가 모두 401이다. 32자 이상 무작위 값을 쓴다 (예: `openssl rand -hex 32`) |
| `MAIL_USERNAME` | (없음) | 인증코드를 보내는 Gmail 주소. 없으면 서버는 뜨지만 인증코드 발송이 실패한다 |
| `MAIL_PASSWORD` | (없음) | Gmail 앱 비밀번호 (Google 계정 비밀번호가 아니다) |
| `MAIL_FROM` | `MAIL_USERNAME` 값 | 보내는 사람 주소 |
| `MAIL_HOST`, `MAIL_PORT` | `smtp.gmail.com`, `587` | SMTP 서버 |
| `TERMS_SERVICE_URL` | (없음) | 서비스 이용약관 전문 주소. `GET /v1/terms`가 그대로 준다 |
| `TERMS_PRIVACY_URL` | (없음) | 개인정보 수집·이용 동의 전문 주소 |
| `TRUSTED_PROXIES` | 루프백(127.x, ::1) | `X-Forwarded-For`를 믿을 프록시 주소. 정규식이다 (예: `10\.0\.1\.5`) |
| `AWS_S3_BUCKET` | (없음) | 프로필·모집글·클럽 사진을 저장할 S3 버킷. 없으면 서버는 뜨지만 사진 올리기가 실패한다 |
| `AWS_REGION` | `ap-northeast-2` | S3 버킷의 리전 (서울) |
| `AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY` | (없음) | S3에 쓸 수 있는 IAM 사용자 키. 서버에 IAM 역할을 붙였으면 넣지 않는다 |

프록시(nginx, 로드밸런서) 뒤에서 돌릴 때는 프록시가 `X-Forwarded-For` 헤더를 붙여야 한다. 안 붙이면 로그인 속도 제한(IP당 1분 30번)에 모든 사용자가 한 사람처럼 묶인다. 프록시가 같은 서버에 있지 않으면 `TRUSTED_PROXIES`에 프록시 주소를 넣는다. 그 밖의 주소에서 온 헤더는 믿지 않는다.

사진은 S3 주소(`https://{버킷}.s3.{리전}.amazonaws.com/profile/7_1733148000.jpg`)를 앱이 그대로 보여 준다. 그래서 버킷의 `profile/`, `post/`, `club/` 아래 파일은 누구나 읽을 수 있게 버킷 정책을 열어 둔다 (쓰기는 서버 키만). 서버 키에는 그 버킷의 `s3:PutObject` 권한만 주면 된다.

JWT 키 만드는 방법과 규칙은 `docs/contracts/jwt.md`에 있다. PEM은 줄바꿈 대신 `\n`을 넣어 한 줄로 넣어도 된다.

## 구조

```
src/main/java/com/example/own/
├── global/            공통 에러 형식(ErrorCode, BusinessException), 보안 설정
├── auth/ user/ follow/ block/ post/ participation/ club/
├── recommendation/ ai/ notification/ mypage/
├── internal/          Nest 전용 내부 API
└── event/             Redis 이벤트 발행
```

각 패키지의 `package-info.java`에 관련 PRD 규칙과 계약 문서가 적혀 있다.

## Claude Code 하네스

| 위치 | 하는 일 |
| --- | --- |
| `CLAUDE.md` | 레포 역할, 명령, 꼭 지킬 것, 완료 기준 |
| `.claude/rules/` | 해당 폴더 파일을 만질 때만 읽히는 규칙 (참가, 모집글, 이벤트, 인증, 팔로우·차단, API 계약) |
| `.claude/skills/` | `/implement FR-ID`, `/concurrency-test`, `/audit` |
| `.claude/agents/` | `prd-checker`, `backend-reviewer` (읽기 전용 검토) |
| `.claude/settings.json` | `docs/` 수정 막기, 끝낼 때 `./gradlew test`, 대화 압축 뒤 핵심 규칙 다시 넣기, `.env` 읽기 막기 |

훅은 bash로 돈다. Windows에서는 Git Bash가 있어야 한다. 파일 수정 뒤 포매터는 아직 정하지 않아서 넣지 않았다.
