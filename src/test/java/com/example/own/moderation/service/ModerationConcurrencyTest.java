package com.example.own.moderation.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.own.club.domain.ClubJoinType;
import com.example.own.club.domain.ClubRole;
import com.example.own.event.EventPublisher;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.moderation.domain.ModerationCategory;
import com.example.own.moderation.domain.ReleaseRequestStatus;
import com.example.own.moderation.service.StrikeRecorder.CheckedMessage;
import com.example.own.support.ClubRows;
import com.example.own.support.UserRows;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * 동시에 걸리거나 같은 메시지가 두 번 와도 횟수가 맞는지 본다 (이슈 #144, PRD v2 BR-79, BR-83). 테스트 DB는 H2(MySQL 모드)다.
 * 스레드마다 트랜잭션이 따로여야 해서 @Transactional을 붙이지 않는다. ./gradlew concurrencyTest 로만 돈다.
 */
@Tag("concurrency")
@SpringBootTest
class ModerationConcurrencyTest {

    private static final List<ModerationCategory> INSULT = List.of(ModerationCategory.INSULT);

    @Autowired
    StrikeRecorder recorder;

    @Autowired
    TimeoutReleaseService releases;

    @Autowired
    JdbcTemplate jdbc;

    @MockitoBean
    EventPublisher events;

    long user;
    long other;
    long leader;
    long clubId;

    @BeforeEach
    void setUp() {
        String key = UUID.randomUUID().toString().substring(0, 6);
        user = UserRows.insert(jdbc, "a" + key);
        other = UserRows.insert(jdbc, "b" + key);
        leader = UserRows.insert(jdbc, "c" + key);
        clubId = ClubRows.insert(jdbc, "M" + key, leader, 10, ClubJoinType.INSTANT);
        ClubRows.addMember(jdbc, clubId, user, ClubRole.MEMBER);
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("delete from timeout_release_requests where club_id = ?", clubId);
        jdbc.update("delete from flagged_contents");
        jdbc.update("delete from moderated_messages");
        jdbc.update("delete from moderation_strikes where user_id in (?, ?)", user, other);
        jdbc.update("delete from club_members where club_id = ?", clubId);
        jdbc.update("delete from clubs where id = ?", clubId);
        jdbc.update("delete from users where id in (?, ?, ?)", user, other, leader);
    }

    @RepeatedTest(5)
    void 같은_메시지_묶음이_동시에_와도_한_번만_센다() throws Exception {
        List<Object> results = together(4, () -> recorder.recordMessages(List.of(message(1, user), message(2, other))));

        assertThat(results).noneMatch(Exception.class::isInstance);
        assertThat(strikes(user)).isEqualTo(1);
        assertThat(strikes(other)).isEqualTo(1);
    }

    @RepeatedTest(5)
    void 겹친_댓글_요청이_모두_걸려도_한_번만_센다() throws Exception {
        Instant requestedAt = Instant.now();

        List<Object> results = together(3, () -> {
            recorder.recordComment(user, "글", requestedAt, INSULT);
            return "ok";
        });

        assertThat(results).containsOnly("ok");
        assertThat(strikes(user)).isEqualTo(1);

        recorder.recordComment(user, "글", Instant.now(), INSULT);

        assertThat(strikes(user)).as("알려준 뒤 다시 보낸 댓글은 센다").isEqualTo(2);
    }

    @RepeatedTest(5)
    void 해제_요청을_동시에_보내도_하나만_된다() throws Exception {
        timeout();

        List<Object> results = together(4, () -> releases.request(clubId, user, "풀어 주세요"));

        assertOnlyOneSucceeds(results, ErrorCode.RELEASE_REQUEST_ALREADY_SENT);
    }

    @RepeatedTest(5)
    void 풀기를_동시에_눌러도_한_번만_된다() throws Exception {
        timeout();
        long requestId = releases.request(clubId, user, "풀어 주세요").requestId();

        List<Object> results = together(4,
                () -> releases.decide(clubId, requestId, leader, ReleaseRequestStatus.RELEASED));

        assertOnlyOneSucceeds(results, ErrorCode.RELEASE_REQUEST_NOT_PENDING);
    }

    private void timeout() {
        recorder.recordComment(user, "글", Instant.now(), INSULT);
        recorder.recordComment(user, "글", Instant.now(), INSULT);
    }

    private static CheckedMessage message(long id, long userId) {
        return new CheckedMessage(id, userId, "글", Instant.now().plusSeconds(60), INSULT);
    }

    private static void assertOnlyOneSucceeds(List<Object> results, ErrorCode rest) {
        assertThat(results.stream().filter(result -> !(result instanceof Exception))).hasSize(1);
        assertThat(results.stream().filter(Exception.class::isInstance))
                .allSatisfy(e -> assertThat(((BusinessException) e).errorCode()).isEqualTo(rest));
    }

    private int strikes(long userId) {
        return jdbc.queryForObject("select count(*) from moderation_strikes where user_id = ?", Integer.class, userId);
    }

    /** 같은 일을 동시에 시작한다. 결과나 던진 예외를 준다. */
    private static List<Object> together(int threads, Callable<Object> task) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            CountDownLatch start = new CountDownLatch(1);
            List<Future<Object>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    try {
                        return task.call();
                    } catch (Exception e) {
                        return e;
                    }
                }));
            }
            start.countDown();
            List<Object> results = new ArrayList<>();
            for (Future<Object> future : futures) {
                results.add(future.get(30, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }
}
