package com.example.own.attendance.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.own.attendance.domain.AttendanceStatus;
import com.example.own.attendance.dto.AttendanceRecordRequest.Item;
import com.example.own.club.domain.ClubJoinType;
import com.example.own.club.domain.ClubRole;
import com.example.own.club.service.ClubManageService;
import com.example.own.global.error.BusinessException;
import com.example.own.support.ClubRows;
import com.example.own.support.UserRows;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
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
 * 출석을 처음 저장하는 요청, 대리인 지정, 강퇴가 겹쳐도 기록이 두 줄이 되거나 없어진 대리인이 남지 않는다.
 * 테스트 DB는 H2(MySQL 모드)라 락 동작이 MySQL과 다를 수 있다.
 */
@Tag("concurrency")
@SpringBootTest
class AttendanceConcurrencyTest {

    @Autowired
    AttendanceService service;

    @Autowired
    AttendanceCloser closer;

    @Autowired
    ClubManageService manageService;

    @Autowired
    JdbcTemplate jdbc;

    long leader;
    long member;
    long clubId;

    @BeforeEach
    void setUp() {
        leader = UserRows.insert(jdbc, "출석동시클럽장");
        member = UserRows.insert(jdbc, "출석동시멤버");
        clubId = ClubRows.insert(jdbc, "출석동시클럽", leader, 20, ClubJoinType.INSTANT);
        ClubRows.addMember(jdbc, clubId, member, ClubRole.MEMBER);
    }

    @AfterEach
    void tearDown() {
        jdbc.update("delete from outbox_event");
        jdbc.update("delete from attendances");
        jdbc.update("delete from attendance_sheets");
        jdbc.update("delete from posts where club_id = ?", clubId);
        jdbc.update("delete from club_kicked_members where club_id = ?", clubId);
        jdbc.update("delete from club_members where club_id = ?", clubId);
        jdbc.update("delete from clubs where id = ?", clubId);
        jdbc.update("delete from users where id in (?, ?)", leader, member);
    }

    @RepeatedTest(10)
    void 처음_저장이_겹쳐도_모두_성공하고_한_벌만_남는다() throws Exception {
        long postId = endedPost(leader, Duration.ofHours(1));
        Callable<Object> late = () -> service.record(postId, leader, List.of(new Item(leader, AttendanceStatus.LATE)));

        assertThat(run(List.of(late, late, late, late))).isEmpty();

        assertThat(count("select count(*) from attendances where post_id = " + postId)).isEqualTo(1);
        assertThat(count("select count(*) from attendance_sheets where post_id = " + postId)).isEqualTo(1);
    }

    @RepeatedTest(10)
    void 자동_출석_처리가_겹쳐도_한_번만_처리한다() throws Exception {
        long postId = endedPost(leader, Duration.ofHours(50));
        Callable<Object> close = () -> closer.close(postId, Instant.now());

        assertThat(run(List.of(close, close, close))).isEmpty();

        assertThat(count("select count(*) from attendances where post_id = " + postId)).isEqualTo(1);
    }

    @RepeatedTest(10)
    void 대리인_지정과_강퇴가_겹쳐도_강퇴된_사람은_대리인이_아니다() throws Exception {
        long postId = endedPost(member, Duration.ofHours(1));

        List<Throwable> errors = run(List.of(
                () -> service.assignDeputy(postId, leader, member),
                () -> {
                    manageService.kick(clubId, leader, member);
                    return null;
                }));

        // 강퇴가 먼저면 INVALID_DEPUTY로 실패한다. 그 밖의 실패는 없다
        assertThat(errors).allSatisfy(error -> assertThat(error).isInstanceOf(BusinessException.class));
        assertThat(service.get(postId, leader).deputy()).isNull();
    }

    private long endedPost(long author, Duration endedBefore) {
        // 시간대까지 넣어야 H2가 서버의 시간대로 잘못 읽지 않는다
        OffsetDateTime end = Instant.now().minus(endedBefore).atOffset(ZoneOffset.UTC);
        OffsetDateTime start = end.minusHours(2);
        jdbc.update("""
                insert into posts (author_id, club_id, join_scope, title, sport, region, place, start_at, start_hour, end_at,
                                   deadline_at, deadline_custom, capacity, confirmed_count, status, description, created_at)
                values (?, ?, 'ANYONE', '출석동시', 'BADMINTON', '12300', '체육관', ?, 10, ?, ?, false, 6, 1, 'ENDED', '설명', ?)
                """, author, clubId, start, end, start, start);
        long postId = jdbc.queryForObject("select max(id) from posts where club_id = ?", Long.class, clubId);
        jdbc.update("insert into attendance_sheets (post_id, auto_recorded, qr_token, qr_opened_at) values (?, false, 't', ?)",
                postId, start);
        return postId;
    }

    /** @return 실패한 작업의 예외 */
    private static List<Throwable> run(List<Callable<Object>> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Throwable>> futures = new ArrayList<>();
        for (Callable<Object> task : tasks) {
            futures.add(pool.submit(() -> {
                start.await();
                try {
                    task.call();
                    return null;
                } catch (Throwable e) {
                    return e;
                }
            }));
        }
        start.countDown();
        List<Throwable> errors = new ArrayList<>();
        for (Future<Throwable> future : futures) {
            Throwable error = future.get(30, TimeUnit.SECONDS);
            if (error != null) {
                errors.add(error);
            }
        }
        pool.shutdown();
        return errors;
    }

    private int count(String sql) {
        return jdbc.queryForObject(sql, Integer.class);
    }
}
