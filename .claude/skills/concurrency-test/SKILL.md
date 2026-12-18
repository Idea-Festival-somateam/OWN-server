---
name: concurrency-test
description: 참가 신청, 정원 변경, 참가 취소처럼 동시에 요청이 몰리는 기능의 동시성 테스트를 만들고 돌린다. @Tag("concurrency")를 붙여 ./gradlew concurrencyTest로만 돈다. 정원 초과, 중복 확정 같은 Race Condition을 확인할 때 쓴다.
argument-hint: 대상 기능 (예: 참가 신청, FR-JOIN-01)
---

# /concurrency-test $ARGUMENTS

`$ARGUMENTS`의 동시성 테스트를 만든다. 기준은 PRD BR-09a, 10.2와 감사 지시문 5-1(`docs/audit/AUDIT.md`)이다.

## 1. 시나리오 정하기

대상 기능에 맞는 것을 고른다. 감사 지시문 5-1에 있는 경우를 빠뜨리지 않는다.

- 정원보다 많은 사람이 동시에 참가 신청 → 확정 인원이 정원을 넘지 않는다
- 같은 사람이 같은 모임에 동시에 여러 번 신청 → 확정 참가는 하나뿐이다
- 마지막 자리에 대한 신청과 다른 사람의 취소가 동시에 → 인원과 상태(모집 중/모집 완료)가 맞는다
- 정원 변경과 참가 신청이 동시에 → 확정 인원 ≤ 정원, 상태가 전이표와 맞는다
- 마감 시간 경계에서 신청 → 마감 뒤 확정이 없다

## 2. 테스트 틀

```java
@Tag("concurrency")
@SpringBootTest
class ParticipationConcurrencyTest {

    @Test
    void 정원보다_많은_동시_신청에도_정원을_넘지_않는다() throws Exception {
        // given: 정원 N인 모집글, N*3명의 신청자 (작성자가 1명을 차지하므로 받을 수 있는 참가자는 N-1명)
        int threads = 30;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> results = new ArrayList<>();

        for (int i = 0; i < threads; i++) {
            long userId = applicantIds.get(i);
            results.add(pool.submit(() -> {
                ready.countDown();
                start.await();               // 모두 동시에 출발
                participationService.join(postId, userId);
                return null;
            }));
        }
        ready.await();
        start.countDown();
        // 성공·실패 수를 센다. 실패는 CAPACITY_FULL / POST_NOT_OPEN 같은 기대한 에러 코드여야 한다
        pool.shutdown();
        pool.awaitTermination(30, TimeUnit.SECONDS);

        // then: DB에서 직접 센다 (엔티티 캐시 말고)
        // - 확정 참가 수 == N-1
        // - 성공 수 == N-1, 나머지는 기대한 에러 코드
        // - 모집글 상태가 모집 완료(정원)
    }
}
```

- 서비스 메서드를 직접 부른다. 컨트롤러를 거치지 않는다 (인증 필터가 필요 없게).
- 테스트 클래스에 `@Transactional`을 붙이지 않는다. 붙이면 스레드끼리 트랜잭션이 안 나뉘어 테스트가 의미 없다. 데이터 정리는 `@AfterEach`에서 직접 한다.
- 예상한 에러 코드 외의 예외(데드락, 락 타임아웃 등)가 나오면 실패로 본다. 재시도할 수 있는 오류로 바뀌어 나가는지도 확인한다 (PRD 10.2).
- 한 번 통과로 끝내지 않는다. `@RepeatedTest`로 여러 번 돌린다.

## 3. 주의

- 테스트 DB는 H2(MySQL 모드)다. 락 동작이 MySQL과 다를 수 있다. 결과를 보고할 때 이 점을 같이 적는다. 실제 MySQL로 확인하려면 Testcontainers 같은 의존성이 필요하므로 추가하기 전에 사용자에게 묻는다.
- 정원 초과를 DB 수준에서 막는 방법은 PRD 13장에서 미정이다. 구현이 아직 없으면 테스트만 먼저 만들고(실패해도 된다), 방법은 사용자에게 묻는다.

## 4. 실행과 보고

```bash
./gradlew concurrencyTest
```

시나리오별로 통과·실패, 반복 횟수, 실패하면 무엇이 어긋났는지(인원, 상태, 예외 종류)를 보고한다.
