package com.example.own.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Outbox: 같은 트랜잭션에 저장하고, 발행에 실패하거나 구독자가 0이면 같은 eventId로 다시 발행한다 (PRD 13장).
 * 다시 발행 주기를 0으로, 최대 횟수를 3으로 두고 retryPending()을 직접 부른다.
 */
@SpringBootTest(properties = {"own.event.outbox.retry-interval=PT0S", "own.event.outbox.max-attempts=3"})
class OutboxTest {

    @Autowired
    EventPublisher eventPublisher;

    @Autowired
    OutboxRelay relay;

    @Autowired
    TransactionTemplate transactionTemplate;

    @Autowired
    OutboxEventRepository outbox;

    @MockitoBean
    RedisEventSender sender;

    @BeforeEach
    void clean() {
        outbox.deleteAll();
        reset(sender);
    }

    private OwnEvent publishOne() {
        OwnEvent[] event = new OwnEvent[1];
        transactionTemplate.executeWithoutResult(status ->
                event[0] = eventPublisher.publish(new EventPayload.ParticipationConfirmed(42, 12)));
        awaitFirstAttempt(event[0]);
        return event[0];
    }

    /** 커밋 뒤 발행은 별도 스레드에서 돌아서, 첫 시도가 기록될 때까지 기다린다. */
    private void awaitFirstAttempt(OwnEvent event) {
        long deadline = System.currentTimeMillis() + 5000;
        while (row(event).getAttempts() < 1 && System.currentTimeMillis() < deadline) {
            try {
                Thread.sleep(20);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    private OutboxEvent row(OwnEvent event) {
        return outbox.findByEventId(event.eventId().toString()).orElseThrow();
    }

    @Test
    void 이벤트는_본_작업과_같은_트랜잭션에서_Outbox에_저장된다() {
        when(sender.send(anyString())).thenReturn(1L);
        OwnEvent[] event = new OwnEvent[1];

        transactionTemplate.executeWithoutResult(status -> {
            event[0] = eventPublisher.publish(new EventPayload.PostCreated(42, 7));
            // 아직 커밋 전이지만 같은 트랜잭션에서 이미 저장되어 있다
            assertThat(outbox.findByEventId(event[0].eventId().toString())).isPresent();
        });

        OutboxEvent saved = row(event[0]);
        assertThat(saved.getType()).isEqualTo("post.created");
        assertThat(saved.getMessage()).contains(event[0].eventId().toString()).contains("\"postId\":42");
    }

    @Test
    void 구독자가_받았으면_발행_완료로_표시하고_다시_보내지_않는다() {
        when(sender.send(anyString())).thenReturn(1L);

        OwnEvent event = publishOne();
        relay.retryPending();

        assertThat(row(event).getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
        assertThat(row(event).getAttempts()).isEqualTo(1);
        assertThat(row(event).getPublishedAt()).isNotNull();
        verify(sender, times(1)).send(anyString());
    }

    @Test
    void 구독자가_0이면_같은_eventId로_다시_발행한다() {
        when(sender.send(anyString())).thenReturn(0L, 0L, 1L);

        OwnEvent event = publishOne();
        assertThat(row(event).getStatus()).isEqualTo(OutboxStatus.PENDING);
        relay.retryPending();
        assertThat(row(event).getStatus()).isEqualTo(OutboxStatus.PENDING);
        relay.retryPending();

        assertThat(row(event).getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
        assertThat(row(event).getAttempts()).isEqualTo(3);
        ArgumentCaptor<String> sent = ArgumentCaptor.forClass(String.class);
        verify(sender, times(3)).send(sent.capture());
        // 세 번 모두 같은 eventId, 같은 내용이다
        assertThat(sent.getAllValues()).containsOnly(row(event).getMessage());
        assertThat(sent.getAllValues().get(0)).contains(event.eventId().toString());
    }

    @Test
    void Redis_발행이_실패하면_업무는_유지하고_다시_발행한다() {
        when(sender.send(anyString()))
                .thenThrow(new IllegalStateException("redis down"))
                .thenReturn(1L);

        // 예외가 밖으로 나오지 않고 커밋된 업무(Outbox 저장)도 남는다
        OwnEvent event = publishOne();
        assertThat(row(event).getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(row(event).getAttempts()).isEqualTo(1);

        relay.retryPending();

        assertThat(row(event).getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
        assertThat(row(event).getAttempts()).isEqualTo(2);
    }

    @Test
    void 최대_횟수까지_받은_구독자가_없으면_포기한다() {
        when(sender.send(anyString())).thenReturn(0L);

        OwnEvent event = publishOne();
        relay.retryPending();
        relay.retryPending();
        relay.retryPending();
        relay.retryPending();

        assertThat(row(event).getStatus()).isEqualTo(OutboxStatus.FAILED);
        assertThat(row(event).getAttempts()).isEqualTo(3);
        verify(sender, times(3)).send(anyString());
    }

    @Test
    void 롤백되면_Outbox에도_남지_않아_다시_발행되지_않는다() {
        when(sender.send(anyString())).thenReturn(1L);

        assertThatThrownBy(() -> transactionTemplate.executeWithoutResult(status -> {
            eventPublisher.publish(new EventPayload.PostDeleted(42));
            throw new IllegalArgumentException("업무 실패");
        })).isInstanceOf(IllegalArgumentException.class);
        relay.retryPending();

        assertThat(outbox.count()).isZero();
        verify(sender, never()).send(anyString());
    }

    @Test
    void 커밋_직후_발행하지_못한_채_서버가_멈춰도_스케줄러가_이어서_보낸다() {
        when(sender.send(anyString())).thenReturn(1L);
        // 서버가 커밋 직후 죽은 상황: Outbox에는 PENDING으로 남았지만 발행 시도는 한 번도 없었다
        OwnEvent event = new OwnEvent(java.util.UUID.randomUUID(), "post.ended", 1,
                java.time.OffsetDateTime.now(), new EventPayload.PostEnded(42));
        outbox.save(OutboxEvent.pending(event, "{\"eventId\":\"" + event.eventId() + "\"}",
                java.time.Instant.now(), java.time.Instant.now().minusSeconds(1)));

        relay.retryPending();

        verify(sender, atLeastOnce()).send(anyString());
        assertThat(row(event).getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
    }

    @Test
    void 이미_발행했거나_포기한_행은_다시_보내지_않는다() {
        when(sender.send(anyString())).thenReturn(1L);
        OwnEvent published = new OwnEvent(java.util.UUID.randomUUID(), "post.ended", 1,
                java.time.OffsetDateTime.now(), new EventPayload.PostEnded(1));
        OwnEvent failed = new OwnEvent(java.util.UUID.randomUUID(), "post.ended", 1,
                java.time.OffsetDateTime.now(), new EventPayload.PostEnded(2));
        java.time.Instant now = java.time.Instant.now();
        OutboxEvent a = OutboxEvent.pending(published, "{}", now, now.minusSeconds(1));
        a.markPublished(now);
        OutboxEvent b = OutboxEvent.pending(failed, "{}", now, now.minusSeconds(1));
        b.markAttemptFailed(now, 1);
        outbox.save(a);
        outbox.save(b);

        relay.retryPending();

        verify(sender, never()).send(anyString());
    }
}
