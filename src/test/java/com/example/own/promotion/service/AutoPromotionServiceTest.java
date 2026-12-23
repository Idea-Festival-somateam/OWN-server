package com.example.own.promotion.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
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
import com.example.own.promotion.domain.PromotionDraft;
import com.example.own.support.ClubRows;
import com.example.own.support.GwangjuRegions;
import com.example.own.support.UserRows;
import com.example.own.user.domain.Sport;
import jakarta.persistence.EntityManager;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

/** 자동 홍보 (PRD v2 BR-93, contracts/api/12-promotion.md). */
@SpringBootTest
@Transactional
class AutoPromotionServiceTest {

    @Autowired
    AutoPromotionService autoPromotions;

    @Autowired
    PromotionService promotions;

    @Autowired
    PostRepository posts;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    EntityManager em;

    @MockitoBean
    PromotionWriter writer;

    @MockitoBean
    NotificationSender notifications;

    long author;
    long follower;
    long postId;

    @BeforeEach
    void setUp() {
        when(writer.write(any())).thenReturn(new PromotionDraft("같이 배드민턴 쳐요", true));
        author = UserRows.insert(jdbc, "작성자");
        follower = UserRows.insert(jdbc, "팔로워");
        follow(follower, author);
        postId = posts.saveAndFlush(post()).getId();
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
            em.flush();
            return new PromotionDraft("문구", true);
        });
        assertThat(sendIfEnabled()).isFalse();

        promotions.changeAuto(postId, author, true);
        when(writer.write(any())).thenAnswer(call -> {
            jdbc.update("update posts set status = 'CLOSED', closed_reason = 'CAPACITY' where id = ?", postId);
            em.clear();
            return new PromotionDraft("문구", true);
        });
        assertThat(sendIfEnabled()).isFalse();

        assertThat(received()).isEmpty();
        verify(notifications, never()).send(any());
    }

    @Test
    void 받을_사람이_없으면_보내지_않고_알리지도_않아서_나중에_직접_보낼_수_있다() {
        jdbc.update("delete from follows");
        promotions.changeAuto(postId, author, true);

        assertThat(sendIfEnabled()).isFalse();

        verify(notifications, never()).send(any());
        assertThat(promotions.status(postId, author).sent()).isNull();
    }

    @Test
    void 켠_뒤에_작성자가_운영진에서_빠져도_작성자의_팔로워와_클럽_멤버에게_보낸다() {
        long leader = UserRows.insert(jdbc, "클럽장");
        long clubId = ClubRows.insert(jdbc, "자동홍보클럽", leader, 20, ClubJoinType.INSTANT);
        ClubRows.addMember(jdbc, clubId, author, ClubRole.STAFF);
        postId = posts.saveAndFlush(post().forClub(clubId, JoinScope.ANYONE)).getId();
        promotions.changeAuto(postId, leader, true);
        jdbc.update("update club_members set role = 'MEMBER' where user_id = ?", author);

        assertThat(sendIfEnabled()).isTrue();

        assertThat(received()).containsExactlyInAnyOrder(follower, leader);
    }

    private boolean sendIfEnabled() {
        em.flush();
        em.clear();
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
        em.flush();
        return jdbc.queryForList("select user_id from notifications where type = 'PROMOTED_POST' and post_id = ?",
                Long.class, postId);
    }
}
