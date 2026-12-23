package com.example.own.club.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;

import com.example.own.club.domain.ClubJoinRequest;
import com.example.own.club.domain.ClubJoinRequestStatus;
import com.example.own.club.domain.ClubJoinType;
import com.example.own.club.repository.ClubJoinRequestRepository;
import com.example.own.club.repository.ClubRepository;
import com.example.own.support.ClubRows;
import com.example.own.support.UserRows;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.config.ScheduledTaskHolder;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/**
 * 가입 신청 자동 만료 (PRD v2 BR-38). 신청마다 별도 트랜잭션으로 처리하므로 테스트는 트랜잭션 없이 돌고, 끝나면 만든 데이터를 지운다.
 */
@SpringBootTest
class ClubJoinRequestExpiryTest {

    static final Instant NOW = Instant.parse("2026-12-30T12:10:00Z");
    static final Instant SEVEN_DAYS_AGO = NOW.minus(Duration.ofDays(7));

    @Autowired
    ClubJoinRequestExpiryService service;

    @Autowired
    ClubJoinRequestExpiry expiry;

    @Autowired
    ClubJoinRequestRepository joinRequests;

    @Autowired
    ScheduledTaskHolder scheduledTasks;

    @Autowired
    JdbcTemplate jdbc;

    @MockitoSpyBean
    ClubRepository clubs;

    long leaderId;
    long clubId;

    @BeforeEach
    void setUp() {
        leaderId = UserRows.insert(jdbc, "만료클럽장");
        clubId = ClubRows.insert(jdbc, "만료 클럽", leaderId, 30, ClubJoinType.APPROVAL);
    }

    @AfterEach
    void tearDown() {
        jdbc.update("delete from club_join_requests");
        jdbc.update("delete from club_members");
        jdbc.update("delete from clubs");
        jdbc.update("delete from users where id = ?", leaderId);
    }

    /** 신청한 사람은 번호만 있으면 된다 */
    private long request(long userId, Instant createdAt) {
        return joinRequests.saveAndFlush(ClubJoinRequest.create(clubId, userId, createdAt)).getId();
    }

    private ClubJoinRequestStatus statusOf(long requestId) {
        return joinRequests.findById(requestId).orElseThrow().getStatus();
    }

    @Test
    void 신청한_지_7일이_된_신청만_만료되고_두_번_돌아도_한_번만_바뀐다() {
        long due = request(1001, SEVEN_DAYS_AGO);
        long waiting = request(1002, SEVEN_DAYS_AGO.plusSeconds(1));
        ClubJoinRequest rejected = ClubJoinRequest.create(clubId, 1003, SEVEN_DAYS_AGO.minusSeconds(1));
        rejected.reject();
        long rejectedId = joinRequests.saveAndFlush(rejected).getId();

        assertThat(service.process(NOW)).isEqualTo(1);
        assertThat(service.process(NOW)).isZero();

        assertThat(statusOf(due)).isEqualTo(ClubJoinRequestStatus.EXPIRED);
        assertThat(statusOf(waiting)).isEqualTo(ClubJoinRequestStatus.PENDING);
        assertThat(statusOf(rejectedId)).isEqualTo(ClubJoinRequestStatus.REJECTED);
    }

    @Test
    void 찾은_뒤에_먼저_처리된_신청은_만료로_바꾸지_않는다() {
        long requestId = request(1001, SEVEN_DAYS_AGO);
        ClubJoinRequest found = joinRequests.findById(requestId).orElseThrow();
        found.cancel();
        joinRequests.saveAndFlush(found);

        assertThat(expiry.expire(clubId, requestId, NOW)).isFalse();

        assertThat(statusOf(requestId)).isEqualTo(ClubJoinRequestStatus.CANCELLED);
    }

    @Test
    void 한_신청이_실패해도_나머지는_만료되고_실패한_것은_다음에_다시_처리한다() {
        long failing = request(1001, SEVEN_DAYS_AGO.minusSeconds(10));
        long otherClub = ClubRows.insert(jdbc, "다른 클럽", leaderId, 30, ClubJoinType.APPROVAL);
        long other = joinRequests.saveAndFlush(ClubJoinRequest.create(otherClub, 1001, SEVEN_DAYS_AGO)).getId();
        doThrow(new IllegalStateException("일부러 낸 실패")).when(clubs).findByIdForUpdate(clubId);

        assertThat(service.process(NOW)).isEqualTo(1);
        assertThat(statusOf(other)).isEqualTo(ClubJoinRequestStatus.EXPIRED);
        assertThat(statusOf(failing)).isEqualTo(ClubJoinRequestStatus.PENDING);

        reset(clubs);
        assertThat(service.process(NOW)).isEqualTo(1);
        assertThat(statusOf(failing)).isEqualTo(ClubJoinRequestStatus.EXPIRED);
    }

    @Test
    void 만료_작업이_스케줄러에_등록되어_있다() {
        assertThat(scheduledTasks.getScheduledTasks())
                .anyMatch(task -> task.toString().contains("ClubJoinRequestExpiryScheduler.run"));
    }
}
