package com.example.own.post.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.example.own.event.EventPayload;
import com.example.own.event.EventPublisher;
import com.example.own.notification.service.NotificationMessage;
import com.example.own.notification.service.NotificationSender;
import com.example.own.post.domain.ClosedReason;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostConditions;
import com.example.own.post.domain.PostStatus;
import com.example.own.post.repository.PostRepository;
import com.example.own.support.UserRows;
import com.example.own.user.domain.Region;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * 자동 마감·종료 (PRD 6장 전이표, BR-04, BR-08).
 * 글마다 별도 트랜잭션으로 처리하므로 테스트는 트랜잭션 없이 돌고,
 * 끝나면 만든 데이터를 지운다.
 * 시간은 정해 둔 NOW를 넘겨서 고정한다.
 */
@SpringBootTest
class PostStateServiceTest {

    static final Instant NOW = Instant.parse("2026-12-10T00:00:00Z");

    @Autowired
    PostStateService service;

    @Autowired
    PostStateTransition transition;

    @Autowired
    PostStateScheduler scheduler;

    @Autowired
    PostRepository posts;

    @Autowired
    JdbcTemplate jdbc;

    @MockitoBean
    EventPublisher events;

    @MockitoBean
    NotificationSender notificationSender;

    long authorId;

    @BeforeEach
    void setUp() {
        reset(events);
        reset(notificationSender);
        authorId = UserRows.insert(jdbc, "author@example.com", "셔틀콕");
    }

    @AfterEach
    void cleanUp() {
        posts.deleteAll();
        jdbc.update("delete from users where id = ?", authorId);
    }

    /** 시작은 시작 오프셋, 종료는 시작 2시간 뒤. 마감은 직접 정한 값(null이면 시작 시간). */
    private long save(Duration startFromNow, Duration deadlineFromNow, PostStatus status, ClosedReason reason) {
        Instant start = NOW.plus(startFromNow);
        Instant deadline = deadlineFromNow == null ? null : NOW.plus(deadlineFromNow);
        Post post = Post.create(authorId, "제목", Sport.BADMINTON, null, Region.BUK_GU, "장소", start,
                start.plus(Duration.ofHours(2)), deadline, 6, PostConditions.NONE, List.of(), "설명",
                NOW.minusSeconds(3600));
        long id = posts.saveAndFlush(post).getId();

        if (status != PostStatus.OPEN) {
            jdbc.update("update posts set status = ?, closed_reason = ? where id = ?",
                    status.name(), reason == null ? null : reason.name(), id);
        }

        return id;
    }

    private Post get(long id) {
        return posts.findById(id).orElseThrow();
    }

    // --- 자동 마감 ---

    @Test
    void 모집_중이고_마감_시간이_지났으면_모집_완료_마감이_된다() {
        long id = save(Duration.ofHours(5), Duration.ofMinutes(-1), PostStatus.OPEN, null);

        assertThat(service.process(NOW)).isEqualTo(1);

        assertThat(get(id).getStatus()).isEqualTo(PostStatus.CLOSED);
        assertThat(get(id).getClosedReason()).isEqualTo(ClosedReason.DEADLINE);
        verify(events, never()).publish(any());
    }

    @Test
    void 마감_시간이_지나면_작성자에게_모집_마감_알림을_보낸다() {
        long id = save(Duration.ofHours(5), Duration.ofMinutes(-1), PostStatus.OPEN, null);

        assertThat(service.process(NOW)).isEqualTo(1);

        assertThat(get(id).getStatus()).isEqualTo(PostStatus.CLOSED);

        verify(notificationSender).send(
                NotificationMessage.postClosed(
                        authorId,
                        id,
                        "제목",
                        ClosedReason.DEADLINE
                )
        );
    }

    @Test
    void 마감_시간_정각에도_마감된다() {
        long id = save(Duration.ofHours(5), Duration.ZERO, PostStatus.OPEN, null);

        service.process(NOW);

        assertThat(get(id).getStatus()).isEqualTo(PostStatus.CLOSED);
    }

    @Test
    void 마감_시간_1초_전에는_그대로다() {
        long id = save(Duration.ofHours(5), Duration.ofSeconds(1), PostStatus.OPEN, null);

        assertThat(service.process(NOW)).isZero();

        assertThat(get(id).getStatus()).isEqualTo(PostStatus.OPEN);
        verify(notificationSender, never()).send(any());
    }

    @Test
    void 마감을_정하지_않은_글은_시작_시간에_마감된다() {
        long before = save(Duration.ofSeconds(1), null, PostStatus.OPEN, null);
        long at = save(Duration.ZERO, null, PostStatus.OPEN, null);

        service.process(NOW);

        assertThat(get(before).getStatus()).isEqualTo(PostStatus.OPEN);
        assertThat(get(at).getStatus()).isEqualTo(PostStatus.CLOSED);
    }

    @Test
    void 정원으로_닫힌_글은_마감_시간이_지나도_모집_완료_정원이_유지된다() {
        long id = save(Duration.ofHours(5), Duration.ofMinutes(-1), PostStatus.CLOSED, ClosedReason.CAPACITY);

        assertThat(service.process(NOW)).isZero();

        assertThat(get(id).getClosedReason()).isEqualTo(ClosedReason.CAPACITY);
        verify(notificationSender, never()).send(any());
    }

    @Test
    void 이미_마감으로_닫힌_글은_다시_처리하지_않는다() {
        long id = save(Duration.ofHours(5), Duration.ofMinutes(-1), PostStatus.CLOSED, ClosedReason.DEADLINE);

        assertThat(service.process(NOW)).isZero();

        assertThat(get(id).getStatus()).isEqualTo(PostStatus.CLOSED);
        verify(notificationSender, never()).send(any());
    }

    @Test
    void 이미_마감된_글은_마감_알림을_중복해서_보내지_않는다() {
        long id = save(Duration.ofHours(5), Duration.ofMinutes(-1), PostStatus.OPEN, null);

        service.process(NOW);
        service.process(NOW);
        service.process(NOW.plusSeconds(60));

        verify(notificationSender, times(1)).send(
                NotificationMessage.postClosed(
                        authorId,
                        id,
                        "제목",
                        ClosedReason.DEADLINE
                )
        );
    }

    // --- 자동 종료 ---

    @Test
    void 모집_완료_마감인_글은_종료_시간이_지나면_종료가_되고_post_ended_이벤트가_나간다() {
        long id = save(Duration.ofHours(-3), Duration.ofHours(-3), PostStatus.CLOSED, ClosedReason.DEADLINE);

        assertThat(service.process(NOW)).isEqualTo(1);

        assertThat(get(id).getStatus()).isEqualTo(PostStatus.ENDED);
        assertThat(get(id).getClosedReason()).isNull();
        verify(events).publish(new EventPayload.PostEnded(id));
    }

    @Test
    void 모집_완료_정원인_글도_종료_시간이_지나면_종료가_된다() {
        long id = save(Duration.ofHours(-3), null, PostStatus.CLOSED, ClosedReason.CAPACITY);

        service.process(NOW);

        assertThat(get(id).getStatus()).isEqualTo(PostStatus.ENDED);
        assertThat(get(id).getClosedReason()).isNull();
        verify(events).publish(new EventPayload.PostEnded(id));
    }

    @Test
    void 자동_마감이_누락돼_모집_중인_채로_종료_시간이_지난_글은_바로_종료가_된다() {
        long id = save(Duration.ofHours(-3), null, PostStatus.OPEN, null);

        assertThat(service.process(NOW)).isEqualTo(1);

        assertThat(get(id).getStatus()).isEqualTo(PostStatus.ENDED);
        verify(events, times(1)).publish(new EventPayload.PostEnded(id));
    }

    @Test
    void 종료된_글에는_모집_마감_알림을_보내지_않는다() {
        long id = save(Duration.ofHours(-3), null, PostStatus.OPEN, null);

        service.process(NOW);

        assertThat(get(id).getStatus()).isEqualTo(PostStatus.ENDED);
        verify(notificationSender, never()).send(any());
    }

    @Test
    void 종료_시간_정각에도_종료되고_1초_전에는_그대로다() {
        long at = save(Duration.ofHours(-2), null, PostStatus.CLOSED, ClosedReason.DEADLINE);
        long before = save(Duration.ofHours(-2).plusSeconds(1), Duration.ofHours(-3),
                PostStatus.CLOSED, ClosedReason.DEADLINE);

        service.process(NOW);

        assertThat(get(at).getStatus()).isEqualTo(PostStatus.ENDED);
        assertThat(get(before).getStatus()).isEqualTo(PostStatus.CLOSED);
    }

    @Test
    void 모집_취소된_글은_종료_시간이_지나도_모집_취소가_유지되고_이벤트도_없다() {
        save(Duration.ofHours(-3), null, PostStatus.CANCELLED, null);

        assertThat(service.process(NOW)).isZero();

        verify(events, never()).publish(any());
        verify(notificationSender, never()).send(any());
    }

    @Test
    void 이미_종료된_글은_다시_처리하지_않아_이벤트가_한_번만_나간다() {
        long id = save(Duration.ofHours(-3), null, PostStatus.CLOSED, ClosedReason.DEADLINE);

        assertThat(service.process(NOW)).isEqualTo(1);
        assertThat(service.process(NOW)).isZero();
        assertThat(service.process(NOW.plusSeconds(3600))).isZero();

        verify(events, times(1)).publish(new EventPayload.PostEnded(id));
    }

    // --- 여러 글, 실패, 중복 실행 ---

    @Test
    void 마감과_종료와_변화_없는_글이_섞여_있어도_각각_처리한다() {
        long toClose = save(Duration.ofHours(5), Duration.ofMinutes(-1), PostStatus.OPEN, null);
        long toEnd = save(Duration.ofHours(-3), null, PostStatus.CLOSED, ClosedReason.DEADLINE);
        long stay = save(Duration.ofHours(5), null, PostStatus.OPEN, null);

        assertThat(service.process(NOW)).isEqualTo(2);

        assertThat(get(toClose).getStatus()).isEqualTo(PostStatus.CLOSED);
        assertThat(get(toEnd).getStatus()).isEqualTo(PostStatus.ENDED);
        assertThat(get(stay).getStatus()).isEqualTo(PostStatus.OPEN);
    }

    /**
     * 한 글의 트랜잭션이 실패하면 해당 글만 롤백된다.
     * 다음 주기에는 실패한 글도 다시 조회되어 처리된다.
     */
    @Test
    void 한_글의_처리가_실패해도_그_글만_되돌아가고_나머지는_처리된다() {
        long fails = save(Duration.ofHours(-3), null, PostStatus.CLOSED, ClosedReason.DEADLINE);
        long ok = save(Duration.ofHours(-3), null, PostStatus.CLOSED, ClosedReason.DEADLINE);

        doThrow(new IllegalStateException("event down"))
                .when(events).publish(new EventPayload.PostEnded(fails));

        assertThat(service.process(NOW)).isEqualTo(1);

        assertThat(get(fails).getStatus()).isEqualTo(PostStatus.CLOSED);
        assertThat(get(ok).getStatus()).isEqualTo(PostStatus.ENDED);

        reset(events);

        assertThat(service.process(NOW)).isEqualTo(1);
        assertThat(get(fails).getStatus()).isEqualTo(PostStatus.ENDED);
    }

    /**
     * 마감 후보로 읽힌 뒤 작성자가 먼저 모집을 취소한 상황.
     * 행을 잠근 뒤 상태를 다시 확인하므로 취소된 글은 마감 처리하지 않는다.
     */
    @Test
    void 후보로_읽은_뒤_다른_요청이_먼저_바꾼_글은_건드리지_않는다() {
        long id = save(Duration.ofHours(5), Duration.ofMinutes(-1), PostStatus.OPEN, null);

        jdbc.update("update posts set status = 'CANCELLED' where id = ?", id);

        assertThat(transition.apply(id, NOW)).isEqualTo(PostStateTransition.Result.NONE);

        assertThat(get(id).getStatus()).isEqualTo(PostStatus.CANCELLED);
    }

    @Test
    void 없는_글은_무시한다() {
        assertThat(transition.apply(999999L, NOW)).isEqualTo(PostStateTransition.Result.NONE);
    }

    @Test
    void 정기_작업은_Clock의_서버_시간으로_처리한다() {
        Instant real = Instant.now();
        Post post = Post.create(authorId, "제목", Sport.BADMINTON, null, Region.BUK_GU, "장소",
                real.plusSeconds(7200), real.plusSeconds(14400), real.plusSeconds(3600),
                6, PostConditions.NONE, List.of(), "설명", real);

        long id = posts.saveAndFlush(post).getId();

        jdbc.update("update posts set deadline_at = ? where id = ?",
                java.sql.Timestamp.from(real.minusSeconds(60)), id);

        scheduler.run();

        assertThat(get(id).getStatus()).isEqualTo(PostStatus.CLOSED);
    }
}