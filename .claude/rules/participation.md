---
paths:
  - "src/**/participation/**"
---

# 참가 규칙 (PRD 5.2, 6.4 · contracts/api/03-posts.md)

원문은 `docs/PRD.md`다. 여기는 요약이라 다르면 PRD를 따른다.

## 참가 확정 (BR-09)

선착순 자동 확정이다. 아래를 모두 서버에서 검증한 뒤에만 확정한다. 실패하면 괄호 안의 에러 코드를 던진다.

1. 모집글 상태가 '모집 중' (`POST_NOT_OPEN`)
2. 마감 시간 전, 서버 시간 기준 (`DEADLINE_PASSED`)
3. 신청자가 작성자가 아님 (`OWN_POST`, BR-10)
4. 참가 조건 충족: 운동 수준, 성별, 나이 (`CONDITION_NOT_MET`, details의 field). 그 종목 수준이 없으면 `LEVEL_NOT_SET`. 나이는 모임 날짜 기준 만 나이
5. 이미 확정된 참가가 없음. 이미 확정된 사람이 다시 요청하면 에러가 아니라 200과 기존 참가 정보를 준다 (재시도 안전, contracts)
6. 확정 인원 < 정원 (`CAPACITY_FULL`)
7. 차단 관계 없음 (`BLOCKED_USER`, BR-25)

새로 확정되면 201이다. 응답 형식은 `contracts/api/03-posts.md`의 `POST /v1/posts/{postId}/participations`를 본다.

## 동시성 (BR-09a, PRD 10.2)

- 동시에 신청이 몰려도 정원을 넘으면 안 된다. 인원을 조회해서 비교하는 코드만으로는 부족하고 DB 수준에서 막는다.
- **모집글 행을 비관적 락(`SELECT ... FOR UPDATE`)으로 먼저 잠그고, 조건을 확인한 뒤 확정한다 (PRD 13장).** 참가 취소, 정원 변경, 일정 변경, 삭제·모집 취소, 자동 마감·종료도 같은 행을 잠근다.
- 한 사람의 중복 확정은 DB 유니크 제약으로도 막는다.
- 한 사람이 한 모임에 '확정' 참가를 둘 이상 가질 수 없다 (6.4). 취소 기록과 확정 기록은 같이 있을 수 있다 (재신청).
- 충돌하면 재시도할 수 있는 오류를 돌려준다.
- 동시성 테스트는 `/concurrency-test`로 만든다.

## 취소와 재모집 (BR-11, BR-12)

- 참가 취소는 마감 시간 전까지만 (`CANCEL_DEADLINE_PASSED`). 참가하지 않았으면 `NOT_PARTICIPATING`.
- '모집 완료(정원)'에서 마감 전 취소로 자리가 나면 자동으로 '모집 중'으로 돌아간다.
- 취소한 사람도 마감 전이고 자리가 있으면 다시 신청할 수 있다.

## 확정·취소 뒤

- DB 트랜잭션이 커밋된 뒤 `participation.confirmed` / `participation.cancelled` 이벤트를 보낸다 (`.claude/rules/events.md`).
- 참가 확정 알림(PARTICIPATION_CONFIRMED)은 작성자에게만 간다. 이 확정으로 정원이 차면 작성자에게 POST_CLOSED 알림도 보낸다.
- 참가 확정은 핵심 이벤트라 기록을 남긴다. 기록 저장이 실패해도 참가는 멈추지 않는다 (PRD 10.5).
