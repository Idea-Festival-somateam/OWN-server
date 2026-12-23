package com.example.own.promotion.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.global.persistence.DeadlockRetry;
import com.example.own.moderation.service.ContentModerator;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostConditions;
import com.example.own.post.repository.PostRepository;
import com.example.own.promotion.domain.PromotionAudience;
import com.example.own.promotion.domain.PromotionDraft;
import com.example.own.support.GwangjuRegions;
import com.example.own.support.UserRows;
import com.example.own.user.domain.Sport;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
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

/** 동시에 보내도 글마다 한 번, 사람마다 하루 3개를 지키는지 본다 (이슈 #147, PRD v2 BR-91, BR-92). 테스트 DB는 H2(MySQL 모드)다. */
@Tag("concurrency")
@SpringBootTest
class PromotionConcurrencyTest {

    @Autowired
    PromotionService promotions;

    @Autowired
    PostRepository posts;

    @Autowired
    JdbcTemplate jdbc;

    @MockitoBean
    ContentModerator moderator;

    final List<Long> users = new ArrayList<>();
    final List<Long> postIds = new ArrayList<>();

    @BeforeEach
    void setUp() {
        users.clear();
        postIds.clear();
    }

    @AfterEach
    void cleanUp() {
        for (long postId : postIds) {
            jdbc.update("delete from promotions where post_id = ?", postId);
            jdbc.update("delete from promotion_plans where post_id = ?", postId);
            jdbc.update("delete from notifications where post_id = ?", postId);
            jdbc.update("delete from posts where id = ?", postId);
        }
        for (long user : users) {
            jdbc.update("delete from follows where follower_id = ? or followee_id = ?", user, user);
        }
        users.forEach(user -> jdbc.update("delete from users where id = ?", user));
    }

    @RepeatedTest(5)
    void 같은_글을_동시에_홍보해도_한_번만_나간다() throws Exception {
        long author = user();
        long follower = follower(author);
        long postId = post(author);

        List<Object> results = together(nCopies(6, () -> send(postId, author)));

        assertThat(results).filteredOn(BusinessException.class::isInstance).hasSize(5)
                .allSatisfy(e -> assertThat(((BusinessException) e).errorCode())
                        .isEqualTo(ErrorCode.PROMOTION_ALREADY_SENT));
        assertThat(received(follower)).isEqualTo(1);
    }

    @RepeatedTest(5)
    void 여러_글이_같은_사람들을_동시에_골라도_하루_3개를_넘지_않는다() throws Exception {
        List<Long> authors = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            authors.add(user());
        }
        List<Long> followers = List.of(user(), user(), user());
        List<Callable<Object>> tasks = new ArrayList<>();
        for (long author : authors) {
            followers.forEach(follower -> follow(follower, author));
            long postId = post(author);
            tasks.add(() -> send(postId, author));
        }

        List<Object> results = together(tasks);

        assertThat(results).filteredOn(BusinessException.class::isInstance).hasSize(3)
                .allSatisfy(e -> assertThat(((BusinessException) e).errorCode())
                        .isEqualTo(ErrorCode.PROMOTION_NO_TARGET));
        assertThat(results).filteredOn(Exception.class::isInstance).hasSize(3);
        assertThat(followers).allSatisfy(follower -> assertThat(received(follower)).isEqualTo(3));
    }

    @RepeatedTest(5)
    void 자동_홍보와_직접_홍보가_겹쳐도_한_번만_나간다() throws Exception {
        long author = user();
        long follower = follower(author);
        long postId = post(author);
        promotions.changeAuto(postId, author, true);
        PromotionFacts facts = promotions.autoFacts(postId).orElseThrow();
        Callable<Object> auto = () -> DeadlockRetry.run(
                () -> promotions.sendAuto(postId, facts, new PromotionDraft("자동 문구", true)));

        List<Object> results = together(List.of(auto, () -> send(postId, author), auto, () -> send(postId, author)));

        assertThat(results).filteredOn(BusinessException.class::isInstance).hasSize(3)
                .allSatisfy(e -> assertThat(((BusinessException) e).errorCode())
                        .isEqualTo(ErrorCode.PROMOTION_ALREADY_SENT));
        assertThat(received(follower)).isEqualTo(1);
    }

    @RepeatedTest(5)
    void 초안_저장과_자동_켜기가_처음에_겹쳐도_둘_다_남는다() throws Exception {
        long author = user();
        long postId = post(author);

        List<Object> results = together(List.of(
                () -> {
                    promotions.rememberDraft(postId, author, new PromotionDraft("초안", true));
                    return "ok";
                },
                () -> {
                    promotions.changeAuto(postId, author, true);
                    return "ok";
                }));

        assertThat(results).containsOnly("ok");
        assertThat(jdbc.queryForMap("select auto_enabled, draft_message from promotion_plans where post_id = ?",
                postId)).containsEntry("auto_enabled", true).containsEntry("draft_message", "초안");
    }

    private Object send(long postId, long author) {
        return DeadlockRetry.run(() -> promotions.send(new PromotionService.Order(postId, author,
                Set.of(PromotionAudience.FOLLOWERS), "같이 해요", false, false)));
    }

    private long user() {
        long id = UserRows.insert(jdbc, UUID.randomUUID().toString().substring(0, 8));
        users.add(id);
        return id;
    }

    private long follower(long author) {
        long follower = user();
        follow(follower, author);
        return follower;
    }

    private void follow(long follower, long followee) {
        jdbc.update("insert into follows (follower_id, followee_id, followed_at) values (?, ?, '2026-12-01 00:00:00')",
                follower, followee);
    }

    private long post(long author) {
        Instant start = Instant.now().plus(Duration.ofDays(3));
        long id = posts.saveAndFlush(Post.create(author, "모임", Sport.BADMINTON, null, GwangjuRegions.BUK_GU, "체육관",
                start, start.plus(Duration.ofHours(2)), null, 6, PostConditions.NONE, List.of(), "같이 해요",
                Instant.now())).getId();
        postIds.add(id);
        return id;
    }

    private int received(long userId) {
        return jdbc.queryForObject("select count(*) from notifications where user_id = ? and type = 'PROMOTED_POST'",
                Integer.class, userId);
    }

    private static List<Callable<Object>> nCopies(int count, Callable<Object> task) {
        return java.util.Collections.nCopies(count, task);
    }

    /** 동시에 시작한다. 결과나 던진 예외를 준다. */
    private static List<Object> together(List<Callable<Object>> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        try {
            CountDownLatch start = new CountDownLatch(1);
            List<Future<Object>> futures = new ArrayList<>();
            for (Callable<Object> task : tasks) {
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
