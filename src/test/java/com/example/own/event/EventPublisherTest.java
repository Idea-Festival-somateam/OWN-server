package com.example.own.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
class EventPublisherTest {

    @Autowired
    EventPublisher eventPublisher;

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
        when(sender.send(anyString())).thenReturn(1L);
    }

    @Test
    void 커밋되면_그_뒤에_한_번_발행한다() {
        OwnEvent[] created = new OwnEvent[1];

        transactionTemplate.executeWithoutResult(status -> {
            created[0] = eventPublisher.publish(new EventPayload.PostCreated(42, 7));
            // 커밋 전에는 아직 나가지 않는다
            verify(sender, never()).send(anyString());
        });

        verify(sender, timeout(2000)).send(org.mockito.ArgumentMatchers.contains(created[0].eventId().toString()));
        assertThat(created[0].type()).isEqualTo("post.created");
        assertThat(created[0].version()).isEqualTo(1);
        assertThat(created[0].occurredAt().getOffset().getTotalSeconds()).isEqualTo(9 * 3600);
    }

    @Test
    void 롤백되면_발행하지도_Outbox에_남기지도_않는다() {
        transactionTemplate.executeWithoutResult(status -> {
            eventPublisher.publish(new EventPayload.PostDeleted(42));
            status.setRollbackOnly();
        });

        verify(sender, never()).send(anyString());
        assertThat(outbox.count()).isZero();
    }

    @Test
    void 예외로_롤백되어도_발행하지_않는다() {
        assertThatThrownBy(() -> transactionTemplate.executeWithoutResult(status -> {
            eventPublisher.publish(new EventPayload.PostEnded(42));
            throw new IllegalArgumentException("업무 실패");
        })).isInstanceOf(IllegalArgumentException.class);

        verify(sender, never()).send(anyString());
        assertThat(outbox.count()).isZero();
    }

    @Test
    void 트랜잭션_밖에서_부르면_거부한다() {
        assertThatThrownBy(() -> eventPublisher.publish(new EventPayload.PostCancelled(42)))
                .isInstanceOf(IllegalStateException.class);

        verify(sender, never()).send(anyString());
    }

    @Test
    void Redis가_느려도_커밋한_요청은_기다리지_않는다() {
        CountDownLatch release = new CountDownLatch(1);
        doAnswer(invocation -> {
            release.await(10, TimeUnit.SECONDS);
            return 1L;
        }).when(sender).send(anyString());

        long start = System.nanoTime();
        transactionTemplate.executeWithoutResult(status ->
                eventPublisher.publish(new EventPayload.PostCreated(42, 7)));
        long elapsedMillis = (System.nanoTime() - start) / 1_000_000;
        release.countDown();

        assertThat(elapsedMillis).isLessThan(2000);
        verify(sender, timeout(2000)).send(anyString());
    }

    @Test
    void 이벤트마다_다른_eventId를_만든다() {
        OwnEvent[] events = new OwnEvent[2];

        transactionTemplate.executeWithoutResult(status -> {
            events[0] = eventPublisher.publish(new EventPayload.UserBlocked(1, 2));
            events[1] = eventPublisher.publish(new EventPayload.UserUnblocked(1, 2));
        });

        assertThat(events[0].eventId()).isNotEqualTo(events[1].eventId());
    }
}
