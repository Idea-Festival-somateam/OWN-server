package com.example.own.promotion.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.own.club.domain.ClubJoinType;
import com.example.own.club.domain.ClubRole;
import com.example.own.notification.domain.NotificationType;
import com.example.own.notification.service.NotificationMessage;
import com.example.own.notification.service.NotificationSender;
import com.example.own.post.domain.JoinScope;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostConditions;
import com.example.own.post.repository.PostRepository;
import com.example.own.post.service.PostShortageService;
import com.example.own.promotion.domain.PromotionAudience;
import com.example.own.promotion.domain.PromotionDraft;
import com.example.own.support.ClubRows;
import com.example.own.support.GwangjuRegions;
import com.example.own.support.UserRows;
import com.example.own.user.domain.Sport;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

/** 자동 홍보 (PRD v2 BR-93, contracts/api/12-promotion.md). */
@SpringBootTest
class AutoPromotionServiceTest {

    @Autowired
    AutoPromotionService autoPromotions;

    @Autowired
    PromotionService promotions;

    @Autowired
    PostShortageService shortages;

    @Autowired
    @Qualifier(AutoPromotionExecutorConfig.NAME)
    ThreadPoolTaskExecutor executor;

    @Autowired
    PostRepository posts;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TransactionTemplate transaction;

    @MockitoBean
    PromotionWriter writer;

    @MockitoBean
    NotificationSender notifications;

    final List<Long> users = new ArrayList<>();
    final List<Long> clubs = new ArrayList<>();
    final List<Long> postIds = new ArrayList<>();
    long author;
    long follower;
    long postId;

    @BeforeEach
    void setUp() {
        when(writer.write(any())).thenReturn(new PromotionDraft("같이 배드민턴 쳐요", true));
        author = user();
        follower = user();
        follow(follower, author);
        postId = save(post());
    }

    /** 실제 트랜잭션 경계를 보려고 테스트를 트랜잭션으로 감싸지 않아서 직접 지운다 */
    @AfterEach
    void cleanUp() {
        for (long id : postIds) {
            for (String table : List.of("promotions", "promotion_plans", "notifications")) {
                jdbc.update("delete from " + table + " where post_id = ?", id);
            }
            jdbc.update("delete from posts where id = ?", id);
        }
        for (long id : clubs) {
            jdbc.update("delete from club_members where club_id = ?", id);
            jdbc.update("delete from clubs where id = ?", id);
        }
        for (long id : users) {
            jdbc.update("delete from follows where follower_id = ? or followee_id = ?", id, id);
        }
        users.forEach(id -> jdbc.update("delete from users where id = ?", id));
    }

    @Test
    void 켜_두면_AI_문구로_보내고_작성자에게_문구와_받은_수를_알린다() {
        promotions.changeAuto(postId, author, true);

        assertThat(sendIfEnabled()).isTrue();

        Map<String, Object> sent = jdbc.queryForMap("select * from promotions where post_id = ?", postId);
        assertThat(sent.get("is_auto")).isEqualTo(true);
        assertThat(sent.get("ai_generated")).isEqualTo(true);
        assertThat(sent.get("sender_id")).isEqualTo(author);
        assertThat(received()).containsExactly(follower);
        ArgumentCaptor<NotificationMessage> message = ArgumentCaptor.forClass(NotificationMessage.class);
        verify(notifications).send(message.capture());
        assertThat(message.getValue().type()).isEqualTo(NotificationType.PROMOTION_SENT);
        assertThat(message.getValue().userId()).isEqualTo(author);
        assertThat(message.getValue().postId()).isEqualTo(postId);
        assertThat(message.getValue().body()).contains("같이 배드민턴 쳐요", "개인 1명", "클럽 0곳");
        assertThat(message.getValue().aiGenerated()).isTrue();

        assertThat(sendIfEnabled()).as("한 번만 보낸다").isFalse();
    }

    @Test
    void 인원_부족_알림이_나가면_자동_홍보를_한_번_보낸다() {
        promotions.changeAuto(postId, author, true);
        makeShortageDue();

        assertThat(shortages.process(Instant.now())).isEqualTo(1);

        verify(notifications, timeout(10_000)).send(argThat(m -> m.type() == NotificationType.PROMOTION_SENT));
        verify(notifications).send(argThat(m -> m.type() == NotificationType.POST_SHORTAGE));
        assertThat(received()).containsExactly(follower);
        assertThat(shortages.process(Instant.now())).isZero();
    }

    @Test
    void 인원_부족_알림이_나간_뒤에_켜면_자동으로_보내지_않는다() throws Exception {
        makeShortageDue();
        shortages.process(Instant.now());
        awaitTrigger();

        promotions.changeAuto(postId, author, true);
        shortages.process(Instant.now());
        awaitTrigger();

        verify(writer, never()).write(any());
        assertThat(received()).isEmpty();
    }

    @Test
    void 켜지_않았거나_껐으면_문구도_쓰지_않는다() {
        assertThat(sendIfEnabled()).isFalse();
        promotions.changeAuto(postId, author, true);
        promotions.changeAuto(postId, author, false);
        assertThat(sendIfEnabled()).isFalse();

        verify(writer, never()).write(any());
        assertThat(received()).isEmpty();
    }

    @Test
    void 문구를_쓰는_동안_끄거나_마감되면_보내지_않는다() {
        promotions.changeAuto(postId, author, true);
        when(writer.write(any())).thenAnswer(call -> {
            promotions.changeAuto(postId, author, false);
            return new PromotionDraft("문구", true);
        });
        assertThat(sendIfEnabled()).isFalse();

        promotions.changeAuto(postId, author, true);
        when(writer.write(any())).thenAnswer(call -> {
            jdbc.update("update posts set status = 'CLOSED', closed_reason = 'CAPACITY' where id = ?", postId);
            return new PromotionDraft("문구", true);
        });
        assertThat(sendIfEnabled()).isFalse();

        assertThat(received()).isEmpty();
        verify(notifications, never()).send(any());
    }

    @Test
    void 받을_사람이_없으면_보내지_않고_알리지도_않아서_나중에_직접_보낼_수_있다() {
        jdbc.update("delete from follows where follower_id = ?", follower);
        promotions.changeAuto(postId, author, true);

        assertThat(sendIfEnabled()).isFalse();

        verify(notifications, never()).send(any());
        assertThat(promotions.status(postId, author).sent()).isNull();
    }

    @Test
    void 켠_뒤에_작성자가_운영진에서_빠져도_작성자의_팔로워와_클럽_멤버에게_보낸다() {
        long leader = user();
        long clubId = ClubRows.insert(jdbc, "자동" + UUID.randomUUID().toString().substring(0, 8), leader, 20, ClubJoinType.INSTANT);
        ClubRows.addMember(jdbc, clubId, author, ClubRole.STAFF);
        clubs.add(clubId);
        postId = save(post().forClub(clubId, JoinScope.ANYONE));
        promotions.changeAuto(postId, leader, true);
        jdbc.update("update club_members set role = 'MEMBER' where user_id = ?", author);

        assertThat(sendIfEnabled()).isTrue();

        assertThat(received()).containsExactlyInAnyOrder(follower, leader);
    }

    @Test
    void AI가_쓰지_못했으면_정해진_문구로_보내고_AI가_썼다고_하지_않는다() {
        when(writer.write(any())).thenAnswer(call -> new PromotionDraft(
                call.<PromotionFacts>getArgument(0).template(), false));
        promotions.changeAuto(postId, author, true);

        assertThat(sendIfEnabled()).isTrue();

        assertThat(jdbc.queryForObject("select ai_generated from promotions where post_id = ?", Boolean.class,
                postId)).isFalse();
    }

    @Test
    void 문구를_쓰는_동안_장소가_바뀌면_지금_내용으로_보낸다() {
        promotions.changeAuto(postId, author, true);
        when(writer.write(any())).thenAnswer(call -> {
            jdbc.update("update posts set place = '바뀐 체육관' where id = ?", postId);
            return new PromotionDraft("옛 체육관에서 만나요", true);
        });

        assertThat(sendIfEnabled()).isTrue();

        assertThat(jdbc.queryForObject("select message from promotions where post_id = ?", String.class, postId))
                .contains("바뀐 체육관").doesNotContain("옛 체육관");
        assertThat(jdbc.queryForObject("select ai_generated from promotions where post_id = ?", Boolean.class,
                postId)).isFalse();
    }

    @Test
    void 직접_보낸_글은_켜져_있어도_다시_보내지_않는다() {
        promotions.changeAuto(postId, author, true);
        promotions.send(new PromotionService.Order(postId, author, Set.of(PromotionAudience.FOLLOWERS), "같이 해요",
                false, false));

        assertThat(sendIfEnabled()).isFalse();

        verify(writer, never()).write(any());
        assertThat(received()).containsExactly(follower);
    }

    @Test
    void 트랜잭션_안에서_부르면_AI를_부르기_전에_막는다() {
        promotions.changeAuto(postId, author, true);

        assertThatThrownBy(() -> transaction.execute(status -> sendIfEnabled()))
                .isInstanceOf(IllegalTransactionStateException.class);
        verify(writer, never()).write(any());
    }

    private long user() {
        long id = UserRows.insert(jdbc, UUID.randomUUID().toString().substring(0, 8));
        users.add(id);
        return id;
    }

    private long save(Post post) {
        long id = posts.saveAndFlush(post).getId();
        postIds.add(id);
        return id;
    }

    private void makeShortageDue() {
        jdbc.update("update posts set shortage_done = 0, shortage_check_at = '2026-01-01 00:00:00' where id = ?", postId);
    }

    /** 맡겨 둔 자동 홍보가 끝날 때까지 기다린다 */
    private void awaitTrigger() throws InterruptedException {
        long end = System.currentTimeMillis() + 10_000;
        while (executor.getActiveCount() > 0 || executor.getQueueSize() > 0) {
            assertThat(System.currentTimeMillis()).isLessThan(end);
            Thread.sleep(20);
        }
    }

    private boolean sendIfEnabled() {
        return autoPromotions.sendIfEnabled(postId);
    }

    private Post post() {
        Instant start = Instant.now().plus(Duration.ofDays(1));
        return Post.create(author, "모임", Sport.BADMINTON, null, GwangjuRegions.BUK_GU, "체육관", start,
                start.plus(Duration.ofHours(2)), null, 6, PostConditions.NONE, List.of(), "같이 해요", Instant.now());
    }

    private void follow(long from, long to) {
        jdbc.update("insert into follows (follower_id, followee_id, followed_at) values (?, ?, '2026-12-01 00:00:00')",
                from, to);
    }

    private List<Long> received() {
        return jdbc.queryForList("select user_id from notifications where type = 'PROMOTED_POST' and post_id = ?",
                Long.class, postId);
    }
}
