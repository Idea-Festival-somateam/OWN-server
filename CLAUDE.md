# OWN Spring 서버

OWN(운동 메이트)의 Spring 메인 서버다. 회원, 프로필, 팔로우, 차단, 모집글, 참가, 추천, AI 챗봇, 마이페이지, 알림, Nest용 내부 API를 맡는다. 채팅은 Nest 서버가 맡는다.

## 문서

- `docs/`는 own-docs 레포(submodule)다. 규칙: `docs/PRD.md`, API 약속: `docs/contracts/api/`, 감사 지시문: `docs/audit/AUDIT.md`
- `docs/` 안은 고치지 않는다 (훅이 막는다). 바꿀 것이 보이면 사용자에게 own-docs에서 고치자고 말한다.

## 명령

Java 21, Spring Boot 4.2, Gradle 9.9 (Groovy).


- 빌드: `./gradlew build` (PowerShell은 `.\gradlew.bat build`)
- 테스트: `./gradlew test` · 동시성 테스트: `./gradlew concurrencyTest` · Redis 테스트(Redis 필요): `./gradlew redisTest`
- 실행: `./gradlew bootRun` (환경 변수 `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `REDIS_HOST`, `REDIS_PORT`, `JWT_PRIVATE_KEY`, `JWT_PUBLIC_KEY`, `JWT_KEY_ID`, `INTERNAL_API_TOKEN`, `AWS_S3_BUCKET`, `AWS_REGION`, `AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY`, `GEMINI_API_KEY`, `GEMINI_MODEL`, `AI_TIMEOUT`, `ANTHROPIC_API_KEY`, `CLAUDE_MODEL`, `CORS_ALLOWED_ORIGINS`)

## 구조

- `com.example.own.<도메인>`: auth, user, follow, block, post, participation, club, attendance, moderation, recommendation, ai, notification, mypage, internal, event. 각 `package-info.java`에 관련 PRD 규칙과 계약 문서가 적혀 있다.
- `com.example.own.global`: 공통 에러(`ErrorCode`, `BusinessException`, `GlobalExceptionHandler`), 보안 설정, JWT(`security.jwt`), 서버 시간(`Clock` 빈)
- 사진 업로드는 `global.storage`를 쓴다: `UploadedImage.from(file)`로 jpg·png·5MB를 검사하고 촬영 위치(GPS)를 지운 뒤, `ImageUploadLimiter.tryAcquire(userId)`로 하루 30번(프로필·모집글·클럽 합산)을 확인하고 `ImageStorage.store(...)`로 S3에 저장한다. 테스트에서는 `ImageStorage`와 `ImageUploadLimiter`를 가짜로 바꾼다.
- 같은 행을 동시에 넣고 지우는데 먼저 잠글 행이 없으면(팔로우, 차단) `global.persistence.DeadlockRetry.run(...)`으로 트랜잭션 하나를 감싼다. MySQL이 교착으로 되돌린 쪽을 다시 한다. H2에서는 교착이 나지 않는다.
- 컨트롤러에서 로그인한 사용자는 `@CurrentUser Long userId`로 받는다.
- 시각은 엔티티에서 `Instant`로 두고 DB에는 UTC로 저장한다. 응답에는 `ClockConfig.toSeoul`로 바꿔 넣는다 (+09:00).
- DB 구조: `db/schema.sql`(빈 DB용 전체 구조), `db/changes/`(이미 쓰는 DB에 실행할 변경 SQL, 날짜 이름). 운영은 `ddl-auto=validate`라 엔티티를 바꾸면 둘 다 고친다. `SchemaFileTest`가 schema.sql을 엔티티와 비교하고, 다르면 `build/generated-schema.sql`을 보고 옮긴다.

## 꼭 지킬 것

1. PRD에 없는 정책은 만들지 않는다. `[미정 Q-n]`이나 정해지지 않은 부분에 걸리면 구현을 멈추고 사용자에게 묻는다.
2. API 경로, 필드 이름, 상태 코드, 에러 코드는 `docs/contracts/api` 그대로 만든다. 실패는 `throw new BusinessException(ErrorCode.X)`로 던진다. 새 에러 코드가 필요하면 먼저 사용자에게 알린다.
3. 사용자는 인증 토큰에서 꺼낸다. 요청 본문이나 쿼리의 사용자 ID를 믿지 않는다.
4. 모집글 상태는 PRD 6장 전이표대로만 바꾼다. 마감·종료는 서버 시간으로 판단한다.
5. 비밀번호, 토큰, 인증코드는 로그에 남기지 않는다.

## 완료 기준 (PRD 1.5)

서버 검증, 권한, 상태 변경, 실패 조건까지 구현하고 테스트해야 끝이다. 응답을 끝낼 때 Stop 훅이 컴파일과 단위 테스트를 돌리고, 실패하면 끝낼 수 없다.

## 작업 방식

- 기능은 `/implement FR-ID`로 시작한다 (예: `/implement FR-JOIN-01`).
- 구현이 끝나면 `prd-checker`와 `backend-reviewer` 서브에이전트로 검토한다.
- 참가, 정원 변경처럼 동시에 요청이 몰리는 기능은 `/concurrency-test`로 테스트를 만든다.
- `/audit`은 사람이 직접 실행한다.
