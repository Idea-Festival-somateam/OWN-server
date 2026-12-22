---
paths:
  - "src/**/event/**"
  - "src/**/internal/**"
---

# 서버 간 통신 (contracts/api/07-server-to-server.md)

원문은 `docs/contracts/api/07-server-to-server.md`다. 이벤트 이름, 필드, 경로는 그대로 쓴다.

## Redis 이벤트 (Spring → Nest)

- 채널은 `own:events` 하나다.
- **DB 트랜잭션이 커밋된 뒤에 보낸다.** (`@TransactionalEventListener(phase = AFTER_COMMIT)` 등) 롤백된 변경이 이벤트로 나가면 안 된다.
- 공통 형식: `eventId`(UUID), `type`, `version`, `occurredAt`(ISO 8601, +09:00), `payload`.
- 종류: post.created, post.deleted, post.cancelled, post.ended, participation.confirmed, participation.cancelled(reason: USER_CANCELLED, WITHDRAWN), user.blocked, user.unblocked, user.withdrawn(MVP 이후).
- Pub/Sub은 메시지를 저장하지 않아서 유실될 수 있다. **Outbox로 대비한다 (PRD 13장).** 본 작업과 같은 트랜잭션에서 이벤트를 DB에 저장하고, 커밋 뒤에 발행한다. 발행에 실패하거나 받은 구독자 수가 0이면 스케줄러가 같은 `eventId`로 다시 발행한다.
- 이벤트 발행이 실패해도 이미 커밋된 업무는 되돌리지 않는다. 실패는 로그로 남긴다.

## 내부 API (Nest → Spring)

- 경로는 `/internal/v1/...`이고 앱에는 열지 않는다.
- `X-Internal-Token` 헤더로 인증한다. 토큰 값은 환경 변수로 받고 코드·로그에 남기지 않는다.
- `/internal/**`은 `internal.security.InternalSecurityConfig` 체인(HIGHEST_PRECEDENCE)이 맡는다. Bearer(JWT) 인증은 섞지 않는다. `SecurityConfig`에 남은 `denyAll`은 혹시 넘어올 때를 막는 예비다.
- 내부 API의 `userId` 쿼리는 Nest가 보낸 값이라 써도 된다. 앱용 API에서는 사용자 ID를 토큰에서만 꺼낸다.
- 응답은 항상 DB의 최신 상태로 만든다 (Nest가 이벤트를 받은 뒤 다시 확인하는 용도).
