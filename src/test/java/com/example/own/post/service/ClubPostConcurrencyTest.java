package com.example.own.post.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.own.club.domain.ClubJoinType;
import com.example.own.club.domain.ClubRole;
import com.example.own.club.service.ClubManageService;
import com.example.own.global.error.BusinessException;
import com.example.own.participation.service.ParticipationJoinService;
import com.example.own.post.domain.JoinScope;
import com.example.own.post.dto.PostCreateRequest;
import com.example.own.support.ClubRows;
import com.example.own.support.GwangjuRegions;
import com.example.own.support.UserRows;
import com.example.own.user.domain.Sport;
import java.time.OffsetDateTime;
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
 * 강퇴와 참가, 해체와 글 작성이 겹쳐도 강퇴된 사람의 확정 참가나 없어진 클럽의 진행 중인 글이 남지 않는다.
 * 테스트 DB는 H2(MySQL 모드)라 락 동작이 MySQL과 다를 수 있다.
 */
@Tag("concurrency")
@SpringBootTest
class ClubPostConcurrencyTest {

    @Autowired
    PostCreateService createService;

    @Autowired
    ParticipationJoinService joinService;

    @Autowired
    ClubManageService manageService;

    @Autowired
    JdbcTemplate jdbc;

    final List<Long> users = new ArrayList<>();
    long leader;
    long member;
    long clubId;

    @BeforeEach
    void setUp() {
        leader = UserRows.insert(jdbc, "글동시클럽장");
        member = UserRows.insert(jdbc, "글동시멤버");
        users.add(leader);
        users.add(member);
        clubId = ClubRows.insert(jdbc, "글동시클럽", leader, 20, ClubJoinType.INSTANT);
        ClubRows.addMember(jdbc, clubId, member, ClubRole.MEMBER);
    }

    @AfterEach
    void tearDown() {
        jdbc.update("delete from outbox_event");
        users.forEach(user -> {
            jdbc.update("delete from activities where user_id = ?", user);
            jdbc.update("delete from notifications where user_id = ?", user);
            jdbc.update("delete from participations where user_id = ?", user);
            jdbc.update("delete from posts where author_id = ?", user);
        });
        jdbc.update("delete from club_kicked_members where club_id = ?", clubId);
        jdbc.update("delete from club_members where club_id = ?", clubId);
        jdbc.update("delete from clubs where id = ?", clubId);
        users.forEach(user -> jdbc.update("delete from users where id = ?", user));
        users.clear();
    }

    @RepeatedTest(10)
    void 강퇴와_참가가_겹쳐도_강퇴된_사람은_확정으로_남지_않는다() throws Exception {
        long postId = createService.create(leader, request()).postId();

        run(List.of(
                () -> joinService.join(postId, member),
                () -> {
                    manageService.kick(clubId, leader, member);
                    return null;
                }));

        assertThat(count("select count(*) from participations where status = 'CONFIRMED' and post_id = " + postId))
                .isZero();
        assertThat(count("select confirmed_count from posts where id = " + postId)).isEqualTo(1);
    }

    @RepeatedTest(10)
    void 해체와_글_작성이_겹쳐도_없어진_클럽의_진행_중인_글이_없다() throws Exception {
        run(List.of(
                () -> createService.create(leader, request()),
                () -> {
                    manageService.disband(clubId, leader);
                    return null;
                }));

        assertThat(count("select count(*) from posts where club_id = " + clubId
                + " and not exists (select 1 from clubs where id = " + clubId + ")")).isZero();
    }

    private PostCreateRequest request() {
        OffsetDateTime start = OffsetDateTime.now().plusDays(3);
        return new PostCreateRequest("정기 모임", Sport.BADMINTON, null, GwangjuRegions.BUK_GU, "체육관", start,
                start.plusHours(2), null, 6, null, null, "같이 해요", clubId, JoinScope.ANYONE);
    }

    /** 실패는 모두 BusinessException이어야 한다. */
    private void run(List<Callable<Object>> tasks) throws Exception {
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
        for (Future<Throwable> future : futures) {
            Throwable error = future.get(30, TimeUnit.SECONDS);
            if (error != null) {
                assertThat(error).isInstanceOf(BusinessException.class);
            }
        }
        pool.shutdown();
    }

    private int count(String sql) {
        return jdbc.queryForObject(sql, Integer.class);
    }
}
