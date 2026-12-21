package com.example.own.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentCaptor.forClass;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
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

    @MockitoBean
    RedisEventSender sender;

    @BeforeEach
    void resetSender() {
        reset(sender);
    }

    @Test
    void 커밋되면_그_뒤에_한_번_발행한다() {
        OwnEvent[] created = new OwnEvent[1];

        transactionTemplate.executeWithoutResult(status -> {
            created[0] = eventPublisher.publish(new EventPayload.PostCreated(42, 7));
            // 커밋 전에는 아직 나가지 않는다
            verify(sender, never()).send(any());
        });

        ArgumentCaptor<OwnEvent> sent = forClass(OwnEvent.class);
        verify(sender, timeout(2000)).send(sent.capture());
        assertThat(sent.getValue()).isSameAs(created[0]);
        assertThat(sent.getValue().type()).isEqualTo("post.created");
        assertThat(sent.getValue().version()).isEqualTo(1);
        assertThat(sent.getValue().eventId()).isNotNull();
        assertThat(sent.getValue().occurredAt().getOffset().getTotalSeconds()).isEqualTo(9 * 3600);
    }

    @Test
    void 롤백되면_발행하지_않는다() {
        transactionTemplate.executeWithoutResult(status -> {
            eventPublisher.publish(new EventPayload.PostDeleted(42));
            status.setRollbackOnly();
        });

        verify(sender, never()).send(any());
    }

    @Test
    void 예외로_롤백되어도_발행하지_않는다() {
        assertThatThrownBy(() -> transactionTemplate.executeWithoutResult(status -> {
            eventPublisher.publish(new EventPayload.PostEnded(42));
            throw new IllegalArgumentException("업무 실패");
        })).isInstanceOf(IllegalArgumentException.class);

        verify(sender, never()).send(any());
    }

    @Test
    void 트랜잭션_밖에서_부르면_거부한다() {
        assertThatThrownBy(() -> eventPublisher.publish(new EventPayload.PostCancelled(42)))
                .isInstanceOf(IllegalStateException.class);

        verify(sender, never()).send(any());
    }

    @Test
    void Redis_발행이_실패해도_커밋된_업무는_되돌리지_않는다() {
        doThrow(new IllegalStateException("redis down")).when(sender).send(any());

        // 예외가 밖으로 나오지 않아야 한다
        transactionTemplate.executeWithoutResult(status ->
                eventPublisher.publish(new EventPayload.ParticipationConfirmed(42, 12)));

        verify(sender).send(any());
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
