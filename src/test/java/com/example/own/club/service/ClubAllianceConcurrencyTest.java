package com.example.own.club.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.own.club.domain.ClubJoinType;
import com.example.own.club.domain.ClubRole;
import com.example.own.event.EventPayload;
import com.example.own.event.EventPublisher;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.notification.service.NotificationSender;
import com.example.own.support.ClubRows;
import com.example.own.support.UserRows;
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
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * 두 클럽이 서로 동시에 연합을 바꿔도 결과가 하나인지 본다 (이슈 #149, PRD v2 BR-50, BR-52).
 * 스레드마다 트랜잭션이 따로여야 해서 @Transactional을 붙이지 않는다. ./gradlew concurrencyTest 로만 돈다.
 */
@Tag("concurrency")
@SpringBootTest
class ClubAllianceConcurrencyTest {

    @Autowired
    ClubAllianceService alliances;

    @Autowired
    ClubManageService manage;

    @Autowired
    JdbcTemplate jdbc;

    @MockitoBean
    EventPublisher events;

    @MockitoBean
    NotificationSender notifications;

    long leaderA;
    long leaderB;
    long both;
    long clubA;
    long clubB;

    @BeforeEach
    void setUp() {
        String key = UUID.randomUUID().toString().substring(0, 6);
        leaderA = UserRows.insert(jdbc, "a" + key);
        leaderB = UserRows.insert(jdbc, "b" + key);
        both = UserRows.insert(jdbc, "c" + key);
        clubA = ClubRows.insert(jdbc, "A" + key, leaderA, 10, ClubJoinType.INSTANT);
        clubB = ClubRows.insert(jdbc, "B" + key, leaderB, 10, ClubJoinType.INSTANT);
        ClubRows.addMember(jdbc, clubA, both, ClubRole.STAFF);
        ClubRows.addMember(jdbc, clubB, both, ClubRole.STAFF);
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("delete from club_alliances where club_a_id = ?", clubA);
        jdbc.update("delete from club_alliance_requests where from_club_id in (?, ?)", clubA, clubB);
        jdbc.update("delete from club_members where club_id in (?, ?)", clubA, clubB);
        jdbc.update("delete from clubs where id in (?, ?)", clubA, clubB);
        jdbc.update("delete from users where id in (?, ?, ?)", leaderA, leaderB, both);
    }

    @RepeatedTest(5)
    void 서로_동시에_요청하면_하나만_대기한다() throws Exception {
        List<Object> results = together(() -> alliances.request(clubA, leaderA, clubB),
                () -> alliances.request(clubB, leaderB, clubA));

        assertOneFailed(results, ErrorCode.ALLIANCE_REQUEST_ALREADY_PENDING);
        assertThat(count("select count(*) from club_alliance_requests where from_club_id in (?, ?)", clubA, clubB))
                .isEqualTo(1);
    }

    @RepeatedTest(5)
    void 같은_요청을_동시에_수락해도_연합은_하나다() throws Exception {
        long requestId = alliances.request(clubA, leaderA, clubB).requestId();

        List<Object> results = together(() -> alliances.accept(clubB, requestId, leaderB),
                () -> alliances.accept(clubB, requestId, leaderB));

        assertOneFailed(results, ErrorCode.ALLIANCE_REQUEST_NOT_PENDING);
        assertThat(count("select count(*) from club_alliances where club_a_id = ? and club_b_id = ?", clubA, clubB))
                .isEqualTo(1);
    }

    @RepeatedTest(5)
    void 두_클럽장이_동시에_풀면_한_번만_풀린다() throws Exception {
        long allianceId = ally();

        List<Object> results = together(() -> end(clubA, allianceId, leaderA), () -> end(clubB, allianceId, leaderB));

        assertOneFailed(results, ErrorCode.ALLIANCE_NOT_FOUND);
        assertThat(published()).containsExactly(new EventPayload.AllianceEnded(allianceId));
    }

    @RepeatedTest(5)
    void 두_클럽에서_동시에_운영진을_해제하면_한_번은_방에서_빠진다() throws Exception {
        long allianceId = ally();

        together(() -> manage.changeStaff(clubA, leaderA, both, ClubRole.MEMBER),
                () -> manage.changeStaff(clubB, leaderB, both, ClubRole.MEMBER));

        assertThat(published()).containsExactly(new EventPayload.AllianceLeft(allianceId, both));
    }

    private long ally() {
        long requestId = alliances.request(clubA, leaderA, clubB).requestId();
        long allianceId = alliances.accept(clubB, requestId, leaderB).allianceId();
        Mockito.clearInvocations(events);
        return allianceId;
    }

    private Object end(long clubId, long allianceId, long leaderId) {
        alliances.end(clubId, allianceId, leaderId);
        return "ok";
    }

    /** 두 일을 같은 순간에 시작한다. 결과는 값이나 BusinessException이고, 다른 예외(교착, 유니크 위반)는 테스트를 실패시킨다 */
    private static List<Object> together(Callable<?> first, Callable<?> second) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            List<Future<Object>> futures = new ArrayList<>();
            for (Callable<?> task : List.of(first, second)) {
                futures.add(pool.submit(() -> {
                    start.await();
                    try {
                        return task.call();
                    } catch (BusinessException e) {
                        return e;
                    }
                }));
            }
            start.countDown();
            List<Object> results = new ArrayList<>();
            for (Future<Object> future : futures) {
                results.add(future.get(20, TimeUnit.SECONDS));
            }
            return results;
        }
    }

    private static void assertOneFailed(List<Object> results, ErrorCode code) {
        assertThat(results).filteredOn(result -> result instanceof BusinessException).singleElement()
                .satisfies(result -> assertThat(((BusinessException) result).errorCode()).isEqualTo(code));
    }

    private List<EventPayload> published() {
        return Mockito.mockingDetails(events).getInvocations().stream()
                .map(call -> (EventPayload) call.getArgument(0)).toList();
    }

    private int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }
}
