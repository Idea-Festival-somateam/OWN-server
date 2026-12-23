package com.example.own.grade.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.own.club.domain.ClubJoinType;
import com.example.own.post.domain.JoinScope;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostConditions;
import com.example.own.post.repository.PostRepository;
import com.example.own.support.ClubRows;
import com.example.own.support.GwangjuRegions;
import com.example.own.support.UserRows;
import com.example.own.user.domain.Level;
import com.example.own.user.domain.Sport;
import com.example.own.user.domain.SportPreference;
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
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/** 평가 기한이 끝난 경기를 OWN 등급에 반영한다 (PRD v2 BR-103~105). 실제 커밋이 필요해서 끝나면 지운다. */
@SpringBootTest
class OwnLevelServiceTest {

    @Autowired
    OwnLevelService service;

    @Autowired
    OwnLevelApplier applier;

    @Autowired
    OwnLevels ownLevels;

    @Autowired
    PostRepository posts;

    @Autowired
    JdbcTemplate jdbc;

    final List<Long> postIds = new ArrayList<>();
    long author;
    long mate;
    long absent;
    long clubId;

    @BeforeEach
    void setUp() {
        author = UserRows.insert(jdbc, "등급작성자");
        mate = UserRows.insert(jdbc, "등급참가자");
        absent = UserRows.insert(jdbc, "등급노쇼");
        UserRows.insertSports(jdbc, mate, new SportPreference(Sport.BADMINTON, null, Level.BEGINNER));
        clubId = ClubRows.insert(jdbc, "등급클럽", author, 20, ClubJoinType.INSTANT);
    }

    @AfterEach
    void tearDown() {
        for (long postId : postIds) {
            for (String table : new String[] {"own_level_games", "game_reviews", "attendances", "attendance_sheets",
                    "participations"}) {
                jdbc.update("delete from " + table + " where post_id = ?", postId);
            }
            jdbc.update("delete from posts where id = ?", postId);
        }
        jdbc.update("delete from own_levels where user_id in (?, ?, ?)", author, mate, absent);
        jdbc.update("delete from video_analyses where user_id = ?", mate);
        jdbc.update("delete from club_members where club_id = ?", clubId);
        jdbc.update("delete from clubs where id = ?", clubId);
        jdbc.update("delete from user_sports where user_id = ?", mate);
        jdbc.update("delete from users where id in (?, ?, ?)", author, mate, absent);
    }

    @Test
    void 평가_기한이_끝난_다섯_경기에서_높음을_받으면_한_단계_오른다() {
        for (int i = 0; i < 5; i++) {
            game(Duration.ofHours(60 - i), "HIGHER");
        }
        assertThat(level()).isEqualTo(Level.BEGINNER);

        service.process(Instant.now());

        assertThat(level()).isEqualTo(Level.INTERMEDIATE);
    }

    @Test
    void 기한이_끝나기_전의_경기는_반영하지_않는다() {
        long postId = game(Duration.ofHours(47), "HIGHER");

        service.process(Instant.now());

        assertThat(applier.apply(postId, Instant.now())).isFalse();
        assertThat(count("own_level_games", postId)).isZero();
    }

    @Test
    void 같은_경기는_두_번_반영되지_않는다() {
        long postId = game(Duration.ofHours(49), "HIGHER");

        assertThat(applier.apply(postId, Instant.now())).isTrue();
        assertThat(applier.apply(postId, Instant.now())).isFalse();
        service.process(Instant.now());

        assertThat(recent()).isEqualTo("H");
    }

    @Test
    void 불참한_사람이_쓴_수준_비교는_세지_않는다() {
        long postId = game(Duration.ofHours(49), "HIGHER");
        review(postId, absent, "LOWER");

        service.process(Instant.now());

        assertThat(recent()).isEqualTo("H");
    }

    @Test
    void 수준을_바꿔도_반영을_시작한_등급은_따라가지_않는다() {
        game(Duration.ofHours(49), "SAME");
        service.process(Instant.now());

        jdbc.update("update user_sports set sport_level = 'ADVANCED' where user_id = ?", mate);

        assertThat(ownLevels.of(mate, Sport.BADMINTON, Level.ADVANCED)).isEqualTo(Level.BEGINNER);
    }

    @Test
    void 영상_등급이_있으면_본인_수준이_아니라_영상_등급에서_시작한다() {
        jdbc.update("""
                insert into video_analyses (user_id, motion, status, ready_score, motion_score, balance_score,
                                            finish_score, confidence, strengths, improvements, created_at, finished_at)
                values (?, 'BADMINTON_SMASH', 'DONE', 4, 4, 4, 4, 'HIGH', '', '', '2026-12-01 00:00:00',
                        '2026-12-01 00:00:10')
                """, mate);
        game(Duration.ofHours(49), "SAME");
        service.process(Instant.now());

        jdbc.update("delete from video_analyses where user_id = ?", mate);

        assertThat(level()).as("반영을 시작한 뒤에는 결과를 지워도 그대로다").isEqualTo(Level.ADVANCED);
    }

    @Tag("concurrency")
    @RepeatedTest(5)
    void 같은_경기를_동시에_반영해도_한_번만_센다() throws Exception {
        long postId = game(Duration.ofHours(49), "HIGHER");
        ExecutorService pool = Executors.newFixedThreadPool(8);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> futures = new ArrayList<>();
        Callable<Boolean> task = () -> {
            start.await();
            return applier.apply(postId, Instant.now());
        };
        for (int i = 0; i < 8; i++) {
            futures.add(pool.submit(task));
        }
        start.countDown();
        int applied = 0;
        for (Future<Boolean> future : futures) {
            applied += future.get(30, TimeUnit.SECONDS) ? 1 : 0;
        }
        pool.shutdown();

        assertThat(applied).isEqualTo(1);
        assertThat(recent()).isEqualTo("H");
    }

    /** 작성자와 참가자가 출석하고 한 명이 노쇼인 클럽 경기. 작성자가 참가자에게 수준 비교를 남겼다. */
    private long game(Duration recordedAgo, String comparison) {
        Instant start = Instant.now().minus(Duration.ofDays(5));
        Post post = Post.create(author, "정기 모임", Sport.BADMINTON, null, GwangjuRegions.BUK_GU, "체육관", start,
                start.plus(Duration.ofHours(2)), null, 6, PostConditions.NONE, List.of(), "같이 해요", start)
                .forClub(clubId, JoinScope.ANYONE);
        long postId = posts.saveAndFlush(post).getId();
        postIds.add(postId);
        for (long user : new long[] {mate, absent}) {
            jdbc.update("""
                    insert into participations (post_id, user_id, status, confirmed_user_id, created_at)
                    values (?, ?, 'CONFIRMED', ?, '2026-12-01 00:00:00')
                    """, postId, user, user);
        }
        jdbc.update("insert into attendance_sheets (post_id, recorded_at, auto_recorded) values (?, ?, false)",
                postId, Timestamp.from(Instant.now().minus(recordedAgo)));
        for (long user : new long[] {author, mate, absent}) {
            jdbc.update("insert into attendances (post_id, user_id, status) values (?, ?, ?)",
                    postId, user, user == absent ? "NO_SHOW" : "PRESENT");
        }
        review(postId, author, comparison);
        return postId;
    }

    private void review(long postId, long reviewer, String comparison) {
        jdbc.update("insert into game_reviews (post_id, reviewer_id, target_id, level_comparison) values (?, ?, ?, ?)",
                postId, reviewer, mate, comparison);
    }

    private Level level() {
        return ownLevels.of(mate, Sport.BADMINTON, Level.BEGINNER);
    }

    private String recent() {
        return jdbc.queryForObject("select recent from own_levels where user_id = ?", String.class, mate);
    }

    private int count(String table, long postId) {
        return jdbc.queryForObject("select count(*) from " + table + " where post_id = ?", Integer.class, postId);
    }
}
