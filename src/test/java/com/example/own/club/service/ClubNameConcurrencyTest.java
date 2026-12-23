package com.example.own.club.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.own.club.domain.ClubJoinType;
import com.example.own.club.dto.ClubCreateRequest;
import com.example.own.club.dto.ClubUpdateRequest;
import com.example.own.global.error.BusinessException;
import com.example.own.support.ClubRows;
import com.example.own.support.UserRows;
import com.example.own.user.domain.Region;
import com.example.own.user.domain.Sport;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.IntFunction;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 같은 이름으로 동시에 만들거나 바꿀 때 (PRD v2 BR-34). 하나만 성공하고 나머지는 CLUB_NAME_DUPLICATED를 받아야 한다.
 * <p>
 * 테스트 DB는 H2(MySQL 모드)라 락 동작이 MySQL과 다를 수 있다.
 */
@Tag("concurrency")
@SpringBootTest
class ClubNameConcurrencyTest {

    private static final int THREADS = 8;
    private static final String OK = "OK";

    @Autowired
    ClubCreateService createService;

    @Autowired
    ClubEditService editService;

    @Autowired
    JdbcTemplate jdbc;

    long userId;

    @BeforeEach
    void setUp() {
        userId = UserRows.insert(jdbc, "동시클럽장");
    }

    @AfterEach
    void tearDown() {
        jdbc.update("delete from outbox_event where type = 'club.created'");
        jdbc.update("delete from club_members where user_id = ?", userId);
        jdbc.update("delete from clubs");
        jdbc.update("delete from users where id = ?", userId);
    }

    @RepeatedTest(5)
    void 같은_이름으로_동시에_만들면_하나만_생기고_이벤트도_하나다() throws Exception {
        List<String> results = runTogether(i -> () -> createService.create(userId, new ClubCreateRequest(
                i % 2 == 0 ? "Own Club" : "ownclub", Sport.BADMINTON, null, Region.values().getFirst(), null, null, 30,
                ClubJoinType.INSTANT)));

        assertOnlyOneSucceeded(results);
        assertThat(jdbc.queryForObject("select count(*) from clubs", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from club_members where user_id = ?", Integer.class, userId))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from outbox_event where type = 'club.created'", Integer.class))
                .isEqualTo(1);
    }

    @RepeatedTest(5)
    void 여러_클럽이_동시에_같은_이름으로_바꾸면_하나만_바뀐다() throws Exception {
        List<Long> clubIds = new ArrayList<>();
        for (int i = 0; i < THREADS; i++) {
            clubIds.add(ClubRows.insert(jdbc, "클럽" + i, userId, 30, ClubJoinType.INSTANT));
        }

        List<String> results = runTogether(i -> () -> editService.edit(clubIds.get(i), userId,
                new ClubUpdateRequest("Own Club", null, null, null, null, null, null, null)));

        assertOnlyOneSucceeded(results);
        assertThat(jdbc.queryForObject("select count(*) from clubs where name_key = 'ownclub'", Integer.class))
                .isEqualTo(1);
    }

    private static void assertOnlyOneSucceeded(List<String> results) {
        assertThat(results).filteredOn(OK::equals).hasSize(1);
        assertThat(results).filteredOn(result -> !OK.equals(result)).containsOnly("CLUB_NAME_DUPLICATED");
    }

    /** 동시에 실행하고 결과를 모은다. 성공이면 OK, 업무 규칙 위반이면 에러 코드다. 그 밖의 예외는 그대로 던져 테스트가 실패한다. */
    private static List<String> runTogether(IntFunction<Callable<?>> task) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        try {
            CountDownLatch ready = new CountDownLatch(THREADS);
            CountDownLatch start = new CountDownLatch(1);
            List<Future<String>> futures = new ArrayList<>();
            for (int i = 0; i < THREADS; i++) {
                Callable<?> work = task.apply(i);
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    try {
                        work.call();
                        return OK;
                    } catch (BusinessException e) {
                        return e.errorCode().name();
                    }
                }));
            }
            ready.await();
            start.countDown();
            List<String> results = new ArrayList<>();
            for (Future<String> future : futures) {
                results.add(future.get(30, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }
}
