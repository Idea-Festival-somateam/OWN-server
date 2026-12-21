package com.example.own.event;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 다른 도메인이 이벤트를 보낼 때 부르는 곳.
 * 반드시 DB 트랜잭션 안에서 부른다. 이벤트는 그 트랜잭션이 커밋된 뒤에만 Redis로 나가고, 롤백되면 나가지 않는다.
 */
@Component
public class EventPublisher {

    private final ApplicationEventPublisher applicationEventPublisher;
    private final Clock clock;

    EventPublisher(ApplicationEventPublisher applicationEventPublisher, Clock clock) {
        this.applicationEventPublisher = applicationEventPublisher;
        this.clock = clock;
    }

    /** @return 만들어진 이벤트 (eventId 확인용) */
    public OwnEvent publish(EventPayload payload) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            // 트랜잭션 밖이면 커밋 뒤 발행 약속을 지킬 수 없고, 이벤트가 조용히 사라진다. 호출한 쪽 실수라서 바로 알린다.
            throw new IllegalStateException("이벤트는 트랜잭션 안에서만 발행할 수 있다: " + payload.type().value());
        }
        OwnEvent event = new OwnEvent(
                UUID.randomUUID(),
                payload.type().value(),
                OwnEvent.CURRENT_VERSION,
                OffsetDateTime.now(clock),
                payload);
        applicationEventPublisher.publishEvent(new EventPublishRequested(event));
        return event;
    }
}
