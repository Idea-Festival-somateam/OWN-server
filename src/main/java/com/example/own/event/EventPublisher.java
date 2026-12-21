package com.example.own.event;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.json.JsonMapper;

/**
 * 다른 도메인이 이벤트를 보낼 때 부르는 곳.
 * 반드시 DB 트랜잭션 안에서 부른다. 이벤트는 그 트랜잭션에서 Outbox에 저장되고,
 * 트랜잭션이 커밋된 뒤에만 Redis로 나간다. 롤백되면 저장도 발행도 없다.
 */
@Component
public class EventPublisher {

    private final ApplicationEventPublisher applicationEventPublisher;
    private final OutboxEventRepository outbox;
    private final OutboxProperties properties;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    EventPublisher(ApplicationEventPublisher applicationEventPublisher, OutboxEventRepository outbox,
                   OutboxProperties properties, JsonMapper jsonMapper, Clock clock) {
        this.applicationEventPublisher = applicationEventPublisher;
        this.outbox = outbox;
        this.properties = properties;
        this.jsonMapper = jsonMapper;
        this.clock = clock;
    }

    /** @return 만들어진 이벤트 (eventId 확인용) */
    public OwnEvent publish(EventPayload payload) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            // 트랜잭션 밖이면 Outbox를 본 작업과 같은 트랜잭션에 저장할 수 없다. 호출한 쪽 실수라서 바로 알린다.
            throw new IllegalStateException("이벤트는 트랜잭션 안에서만 발행할 수 있다: " + payload.type().value());
        }
        OwnEvent event = new OwnEvent(
                UUID.randomUUID(),
                payload.type().value(),
                OwnEvent.CURRENT_VERSION,
                OffsetDateTime.now(clock),
                payload);
        Instant now = Instant.now(clock);
        // 커밋 직후 바로 한 번 보내므로 스케줄러의 첫 재시도는 한 주기 뒤로 둔다
        outbox.save(OutboxEvent.pending(event, jsonMapper.writeValueAsString(event), now,
                now.plus(properties.retryInterval())));
        applicationEventPublisher.publishEvent(new EventPublishRequested(event.eventId().toString()));
        return event;
    }
}
