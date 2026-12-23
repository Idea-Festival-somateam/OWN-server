package com.example.own.review.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.own.club.domain.ClubJoinType;
import com.example.own.post.domain.JoinScope;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostConditions;
import com.example.own.post.repository.PostRepository;
import com.example.own.review.dto.ReviewRequest;
import com.example.own.support.ClubRows;
import com.example.own.support.GwangjuRegions;
import com.example.own.support.UserRows;
import com.example.own.user.domain.Sport;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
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

/** 같은 사람이 평가와 투표를 동시에 여러 번 보내도 실패하지 않고 한 줄만 남는다. 테스트 DB는 H2(MySQL 모드)다. */
@Tag("concurrency")
@SpringBootTest
class ReviewConcurrencyTest {

    private static final int THREADS = 8;

    @Autowired
    ReviewService reviewService;

    @Autowired
    PostRepository posts;

    @Autowired
    JdbcTemplate jdbc;

    long author;
    long mate;
    long clubId;
    long postId;

    @BeforeEach
    void setUp() {
        author = UserRows.insert(jdbc, "평가동시작성");
        mate = UserRows.insert(jdbc, "평가동시참가");
        clubId = ClubRows.insert(jdbc, "평가동시클럽", author, 20, ClubJoinType.INSTANT);
        Instant start = Instant.now().minus(Duration.ofHours(5));
        Post post = Post.create(author, "정기 모임", Sport.BADMINTON, null, GwangjuRegions.BUK_GU, "체육관", start,
                start.plus(Duration.ofHours(2)), null, 6, PostConditions.NONE, List.of(), "같이 해요", start)
                .forClub(clubId, JoinScope.ANYONE);
        postId = posts.saveAndFlush(post).getId();
        jdbc.update("""
                insert into participations (post_id, user_id, status, confirmed_user_id, created_at)
                values (?, ?, 'CONFIRMED', ?, '2026-12-01 00:00:00')
                """, postId, mate, mate);
        jdbc.update("insert into attendance_sheets (post_id, recorded_at, auto_recorded) values (?, ?, false)",
                postId, Timestamp.from(Instant.now().minus(Duration.ofHours(1))));
        for (long user : new long[] {author, mate}) {
            jdbc.update("insert into attendances (post_id, user_id, status) values (?, ?, 'PRESENT')", postId, user);
        }
    }

    @AfterEach
    void tearDown() {
        for (String table : new String[] {"game_reviews", "mvp_votes", "attendances", "attendance_sheets",
                "participations"}) {
            jdbc.update("delete from " + table + " where post_id = ?", postId);
        }
        jdbc.update("delete from posts where id = ?", postId);
        jdbc.update("delete from club_members where club_id = ?", clubId);
        jdbc.update("delete from clubs where id = ?", clubId);
        jdbc.update("delete from users where id in (?, ?)", author, mate);
    }

    @RepeatedTest(5)
    void 평가와_투표를_동시에_보내도_한_줄씩만_남는다() throws Exception {
        List<Callable<Object>> tasks = new ArrayList<>();
        for (int i = 0; i < THREADS; i++) {
            tasks.add(() -> reviewService.write(postId, author, mate, new ReviewRequest(null, 5, "좋아요")));
            tasks.add(() -> reviewService.vote(postId, author, mate));
        }

        runTogether(tasks);

        assertThat(count("game_reviews")).isEqualTo(1);
        assertThat(count("mvp_votes")).isEqualTo(1);
    }

    private void runTogether(List<Callable<Object>> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Object>> futures = new ArrayList<>();
        for (Callable<Object> task : tasks) {
            futures.add(pool.submit(() -> {
                start.await();
                return task.call();
            }));
        }
        start.countDown();
        for (Future<Object> future : futures) {
            future.get(30, TimeUnit.SECONDS);
        }
        pool.shutdown();
    }

    private int count(String table) {
        return jdbc.queryForObject("select count(*) from " + table + " where post_id = ?", Integer.class, postId);
    }
}
