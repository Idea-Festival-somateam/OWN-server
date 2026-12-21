package com.example.own.follow.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.own.block.service.BlockService;
import com.example.own.follow.dto.FollowResponse;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.support.UserRows;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 팔로우 동시성. 같은 팔로우를 여러 번 동시에 보낼 때(버튼 두 번 누름, 앱 재시도)와,
 * 팔로우와 차단이 동시에 올 때 차단된 두 사람 사이에 팔로우가 남지 않는지 본다 (PRD BR-25).
 * 서비스를 직접 부르고, 클래스에 @Transactional을 붙이지 않는다(스레드마다 커밋이 따로여야 한다).
 * 테스트 DB는 H2(MySQL 모드)라 락 동작이 MySQL과 다를 수 있다.
 */
@Tag("concurrency")
@SpringBootTest
class FollowConcurrencyTest {

    private static final int THREADS = 16;

    @Autowired
    FollowService followService;

    @Autowired
    BlockService blockService;

    @Autowired
    JdbcTemplate jdbc;

    long meId;
    long targetId;

    @BeforeEach
    void setUp() {
        meId = UserRows.insert(jdbc, "concurrent-follower@example.com", "동시팔로워");
        targetId = UserRows.insert(jdbc, "concurrent-followee@example.com", "동시대상");
    }

    @AfterEach
    void tearDown() {
        jdbc.update("delete from follows where follower_id in (?, ?) or followee_id in (?, ?)",
                meId, targetId, meId, targetId);
        jdbc.update("delete from blocks where blocker_id in (?, ?)", meId, targetId);
        jdbc.update("delete from users where id in (?, ?)", meId, targetId);
    }

    /** 결과 또는 던진 예외 */
    record Outcome(Object result, Throwable error) {
    }

    private List<Outcome> runTogether(List<Callable<Object>> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        CountDownLatch ready = new CountDownLatch(tasks.size());
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Outcome>> futures = new ArrayList<>();
        for (Callable<Object> task : tasks) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                try {
                    return new Outcome(task.call(), null);
                } catch (Throwable e) {
                    return new Outcome(null, e);
                }
            }));
        }
        ready.await();
        start.countDown();
        List<Outcome> outcomes = new ArrayList<>();
        for (Future<Outcome> future : futures) {
            outcomes.add(future.get(30, TimeUnit.SECONDS));
        }
        pool.shutdown();
        assertThat(pool.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        return outcomes;
    }

    private int followsBetween() {
        return jdbc.queryForObject(
                "select count(*) from follows where (follower_id = ? and followee_id = ?) or (follower_id = ? and followee_id = ?)",
                Integer.class, meId, targetId, targetId, meId);
    }

    @RepeatedTest(5)
    void 같은_팔로우를_동시에_보내도_모두_같은_결과이고_한_줄만_남는다() throws Exception {
        List<Callable<Object>> tasks = new ArrayList<>();
        for (int i = 0; i < THREADS; i++) {
            tasks.add(() -> followService.follow(meId, targetId));
        }

        List<Outcome> outcomes = runTogether(tasks);

        for (Outcome outcome : outcomes) {
            assertThat(outcome.error()).as("예상 밖의 예외").isNull();
            FollowResponse response = (FollowResponse) outcome.result();
            assertThat(response.following()).isTrue();
            assertThat(response.followerCount()).isEqualTo(1);
        }
        assertThat(jdbc.queryForObject("select count(*) from follows where follower_id = ? and followee_id = ?",
                Integer.class, meId, targetId)).isEqualTo(1);
    }

    @RepeatedTest(10)
    void 팔로우와_차단이_동시에_와도_차단된_두_사람_사이에_팔로우가_남지_않는다() throws Exception {
        List<Callable<Object>> tasks = new ArrayList<>();
        // 나는 상대를 여러 번 팔로우하고, 상대는 나를 차단한다
        for (int i = 0; i < THREADS - 1; i++) {
            tasks.add(() -> followService.follow(meId, targetId));
        }
        tasks.add(() -> blockService.block(targetId, meId));

        List<Outcome> outcomes = runTogether(tasks);

        for (Outcome outcome : outcomes) {
            if (outcome.error() != null) {
                // 팔로우는 성공하거나 차단 때문에 거절될 뿐이다
                assertThat(outcome.error()).isInstanceOf(BusinessException.class);
                assertThat(((BusinessException) outcome.error()).errorCode()).isEqualTo(ErrorCode.BLOCKED_USER);
            }
        }
        assertThat(jdbc.queryForObject("select count(*) from blocks where blocker_id = ? and blocked_id = ?",
                Integer.class, targetId, meId)).isEqualTo(1);
        assertThat(followsBetween()).as("차단된 두 사람 사이의 팔로우").isZero();
    }
}
