package com.example.own.attendance.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;

import com.example.own.club.domain.ClubJoinType;
import com.example.own.club.domain.ClubRole;
import com.example.own.participation.domain.Participation;
import com.example.own.participation.repository.ParticipationRepository;
import com.example.own.post.domain.JoinScope;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostConditions;
import com.example.own.post.repository.PostRepository;
import com.example.own.support.ClubRows;
import com.example.own.support.GwangjuRegions;
import com.example.own.support.UserRows;
import com.example.own.user.domain.Sport;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.config.ScheduledTaskHolder;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/**
 * 자동 출석 처리 (PRD v2 BR-56). 모임마다 별도 트랜잭션으로 처리하므로 테스트는 트랜잭션 없이 돌고, 끝나면 만든 데이터를 지운다.
 */
@SpringBootTest
class AttendanceCloseServiceTest {

    static final Instant NOW = Instant.parse("2026-12-10T00:00:00Z");

    @Autowired
    AttendanceCloseService service;

    @Autowired
    AttendanceCloser closer;

    @MockitoSpyBean
    PostRepository posts;

    @Autowired
    ParticipationRepository participations;

    @Autowired
    ScheduledTaskHolder scheduledTasks;

    @Autowired
    JdbcTemplate jdbc;

    long leader;
    long member;
    long clubId;

    @BeforeEach
    void setUp() {
        leader = UserRows.insert(jdbc, "자동클럽장");
        member = UserRows.insert(jdbc, "자동멤버");
        clubId = ClubRows.insert(jdbc, "자동출석클럽", leader, 20, ClubJoinType.INSTANT);
        ClubRows.addMember(jdbc, clubId, member, ClubRole.MEMBER);
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("delete from attendances");
        jdbc.update("delete from attendance_sheets");
        jdbc.update("delete from participations");
        jdbc.update("delete from posts");
        jdbc.update("delete from club_members where club_id = ?", clubId);
        jdbc.update("delete from clubs where id = ?", clubId);
        jdbc.update("delete from users where id in (?, ?)", leader, member);
    }

    /** NOW보다 그만큼 전에 끝난, 멤버 한 명이 참가한 모임 */
    private long save(Duration endedBefore, boolean clubPost) {
        Instant end = NOW.minus(endedBefore);
        Instant start = end.minus(Duration.ofHours(2));
        Post post = Post.create(leader, "제목", Sport.BADMINTON, null, GwangjuRegions.BUK_GU, "장소", start, end, null, 6,
                PostConditions.NONE, List.of(), "설명", start.minusSeconds(3600));
        if (clubPost) {
            post.forClub(clubId, JoinScope.ANYONE);
        }
        long postId = posts.saveAndFlush(post).getId();
        participations.saveAndFlush(Participation.confirm(postId, member, start.minusSeconds(1800)));
        return postId;
    }

    private List<String> statuses(long postId) {
        return jdbc.queryForList("select status from attendances where post_id = ? order by user_id", String.class, postId);
    }

    /** 방장이 QR을 띄워 자기 출석만 있는 상태 */
    private void openQr(long postId) {
        jdbc.update("insert into attendance_sheets (post_id, auto_recorded, qr_token, qr_opened_at) values (?, false, 't', ?)",
                postId, "2026-12-01 00:00:00");
        jdbc.update("insert into attendances (post_id, user_id, status) values (?, ?, 'PRESENT')", postId, leader);
    }

    @Test
    void 끝난_모임은_안_찍은_사람을_노쇼로_마감하고_두_번_돌아도_한_번만_처리한다() {
        long due = save(Duration.ZERO, true);
        openQr(due);
        long running = save(Duration.ofSeconds(-1), true);
        openQr(running);

        assertThat(service.process(NOW)).isEqualTo(1);
        assertThat(service.process(NOW)).isZero();

        assertThat(statuses(due)).containsExactly("PRESENT", "NO_SHOW");
        assertThat(jdbc.queryForObject("select auto_recorded from attendance_sheets where post_id = ?",
                Boolean.class, due)).isTrue();
        assertThat(statuses(running)).containsExactly("PRESENT");
    }

    @Test
    void 개인_모집글도_마감한다() {
        long personal = save(Duration.ofHours(1), false);
        openQr(personal);

        assertThat(service.process(NOW)).isEqualTo(1);

        assertThat(statuses(personal)).containsExactly("PRESENT", "NO_SHOW");
    }

    @Test
    void QR을_띄우지_않은_모임과_취소된_글에는_출석이_생기지_않는다() {
        long noQr = save(Duration.ofHours(50), true);
        long cancelled = save(Duration.ofHours(50), true);
        openQr(cancelled);
        jdbc.update("delete from attendances");
        jdbc.update("update posts set status = 'CANCELLED' where id = ?", cancelled);

        assertThat(service.process(NOW)).isZero();
        assertThat(closer.close(noQr, NOW)).isFalse();
        assertThat(closer.close(cancelled, NOW)).isFalse();

        assertThat(jdbc.queryForObject("select count(*) from attendances", Integer.class)).isZero();
    }

    @Test
    void 이미_기록한_모임은_바꾸지_않는다() {
        long postId = save(Duration.ofHours(1), true);
        openQr(postId);
        jdbc.update("update attendance_sheets set recorded_at = ? where post_id = ?", "2026-12-09 00:00:00", postId);

        assertThat(service.process(NOW)).isZero();
        assertThat(closer.close(postId, NOW)).isFalse();

        assertThat(statuses(postId)).containsExactly("PRESENT");
    }

    @Test
    void 한_모임이_실패해도_나머지는_처리하고_실패한_것은_다음에_다시_처리한다() {
        long failing = save(Duration.ofHours(3), true);
        openQr(failing);
        long other = save(Duration.ofHours(2), true);
        openQr(other);
        doThrow(new IllegalStateException("일부러 낸 실패")).when(posts).findByIdForUpdate(failing);

        assertThat(service.process(NOW)).isEqualTo(1);
        assertThat(statuses(other)).hasSize(2);
        assertThat(statuses(failing)).hasSize(1);

        reset(posts);
        assertThat(service.process(NOW)).isEqualTo(1);
        assertThat(statuses(failing)).hasSize(2);
    }

    @Test
    void 자동_출석_작업이_스케줄러에_등록되어_있다() {
        assertThat(scheduledTasks.getScheduledTasks())
                .anyMatch(task -> task.toString().contains("AttendanceCloseScheduler.run"));
    }
}
