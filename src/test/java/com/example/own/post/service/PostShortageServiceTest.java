package com.example.own.post.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.own.notification.domain.NotificationType;
import com.example.own.notification.service.NotificationMessage;
import com.example.own.notification.service.NotificationSender;
import com.example.own.post.domain.ClosedReason;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostConditions;
import com.example.own.post.domain.PostStatus;
import com.example.own.post.repository.PostRepository;
import com.example.own.support.GwangjuRegions;
import com.example.own.support.UserRows;
import com.example.own.user.domain.Sport;
import jakarta.persistence.EntityManager;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

/** 인원 부족 알림 (PRD v2 BR-86, contracts/api/12-promotion.md). */
@SpringBootTest
@Transactional
class PostShortageServiceTest {

    static final Instant WRITTEN = Instant.parse("2026-12-10T00:00:00Z");
    static final Instant DEADLINE = WRITTEN.plus(Duration.ofDays(5));
    static final Instant START = DEADLINE.plus(Duration.ofDays(5));
    static final Instant CHECK = DEADLINE.minus(Duration.ofHours(24));

    @Autowired
    PostShortageService service;

    @Autowired
    PostRepository posts;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    EntityManager em;

    @MockitoBean
    NotificationSender notifications;

    long authorId;

    @BeforeEach
    void setUp() {
        authorId = UserRows.insert(jdbc, "셔틀콕");
    }

    @Test
    void 마감_24시간_전이_되면_작성자에게_한_번만_알린다() {
        Post post = save(WRITTEN, DEADLINE, 6, 2);

        assertThat(service.process(CHECK.minusSeconds(1))).isZero();
        assertThat(service.process(CHECK)).isEqualTo(1);
        em.flush();
        assertThat(service.process(CHECK.plusSeconds(60))).isZero();

        assertThat(sent()).singleElement().satisfies(message -> {
            assertThat(message.userId()).isEqualTo(authorId);
            assertThat(message.type()).isEqualTo(NotificationType.POST_SHORTAGE);
            assertThat(message.postId()).isEqualTo(post.getId());
            assertThat(message.body()).isEqualTo("정기 모임 모집이 12/15(화) 09:00에 끝나는데 지금 6명 중 2명이 모였어요.");
        });
    }

    @ParameterizedTest
    @CsvSource({"6, 2, 1", "6, 3, 0", "5, 2, 1", "5, 3, 0", "2, 1, 0", "3, 1, 1"})
    void 절반보다_적을_때만_알리고_딱_절반이면_알리지_않는다(int capacity, int confirmed, int expected) {
        save(WRITTEN, DEADLINE, capacity, confirmed);

        assertThat(service.process(CHECK)).isEqualTo(expected);
    }

    @Test
    void 마감까지_24시간이_남지_않은_채로_쓴_글은_마감을_미뤄도_알리지_않는다() {
        Post late = save(CHECK.plusSeconds(1), DEADLINE, 6, 1);
        Post exact = save(CHECK, DEADLINE, 6, 1);

        assertThat(service.process(CHECK.plusSeconds(1))).isEqualTo(1);
        assertThat(sent().getFirst().postId()).isEqualTo(exact.getId());

        late.extendDeadline(START, CHECK.plusSeconds(2));
        em.flush();
        assertThat(service.process(START.minusSeconds(1))).isZero();
    }

    @Test
    void 알린_뒤에_마감이나_일정을_미뤄도_다시_보내지_않는다() {
        Post post = save(WRITTEN, DEADLINE, 6, 1);
        service.process(CHECK);

        post.extendDeadline(DEADLINE.plus(Duration.ofDays(2)), CHECK);
        em.flush();
        assertThat(service.process(DEADLINE.plus(Duration.ofDays(1)))).isZero();
        changeSchedule(post, START.plus(Duration.ofDays(3)), null, CHECK);
        em.flush();
        assertThat(service.process(START.plus(Duration.ofDays(2)))).isZero();
    }

    @Test
    void 아직_알리지_않았으면_바뀐_마감에_맞춰_본다() {
        Post post = save(WRITTEN, DEADLINE, 6, 1);
        changeSchedule(post, START, DEADLINE.plus(Duration.ofDays(1)), WRITTEN);
        em.flush();

        assertThat(service.process(CHECK)).isZero();
        assertThat(service.process(CHECK.plus(Duration.ofDays(1)))).isEqualTo(1);
    }

    @Test
    void 볼_때_인원이_충분했으면_마감이_그대로인_동안은_다시_보지_않는다() {
        Post post = save(WRITTEN, DEADLINE, 6, 3);
        service.process(CHECK);
        post.cancelParticipant(CHECK);
        em.flush();

        assertThat(service.process(CHECK.plusSeconds(60))).isZero();
        changeSchedule(post, START, DEADLINE, CHECK);
        em.flush();
        assertThat(service.process(CHECK.plusSeconds(120))).isZero();
        post.extendDeadline(DEADLINE.plus(Duration.ofDays(2)), CHECK);
        em.flush();
        assertThat(service.process(CHECK.plus(Duration.ofDays(2)))).isEqualTo(1);
    }

    @Test
    void 정원이_찼거나_취소됐거나_마감이_지났으면_알리지_않는다() {
        save(WRITTEN, DEADLINE, 2, 2);
        save(WRITTEN, DEADLINE, 6, 2).cancel(WRITTEN);
        em.flush();
        assertThat(service.process(CHECK)).isZero();

        save(WRITTEN, DEADLINE, 6, 1);
        assertThat(service.process(DEADLINE)).isZero();
        assertThat(sent()).isEmpty();
    }

    @Test
    void 서버가_잠깐_멈췄어도_마감_전이면_늦게라도_알린다() {
        Post closed = save(WRITTEN, DEADLINE, 6, 1);
        assertThat(service.process(DEADLINE.minusSeconds(1))).isEqualTo(1);
        closed.autoClose(DEADLINE);
        assertThat(closed.getStatus()).isEqualTo(PostStatus.CLOSED);
        assertThat(closed.getClosedReason()).isEqualTo(ClosedReason.DEADLINE);
    }

    private Post save(Instant writtenAt, Instant deadlineAt, int capacity, int confirmed) {
        Post post = Post.create(authorId, "정기 모임", Sport.BADMINTON, null, GwangjuRegions.BUK_GU, "체육관", START,
                START.plus(Duration.ofHours(2)), deadlineAt, capacity, PostConditions.NONE, List.of(), "설명", writtenAt);
        for (int i = 1; i < confirmed; i++) {
            post.confirmParticipant(writtenAt);
        }
        return posts.saveAndFlush(post);
    }

    private static void changeSchedule(Post post, Instant startAt, Instant deadlineAt, Instant now) {
        post.changeSchedule(startAt, startAt.plus(Duration.ofHours(2)), deadlineAt, GwangjuRegions.BUK_GU, "체육관",
                null, now);
    }

    private List<NotificationMessage> sent() {
        return Mockito.mockingDetails(notifications).getInvocations().stream()
                .map(call -> (NotificationMessage) call.getArgument(0)).toList();
    }
}
