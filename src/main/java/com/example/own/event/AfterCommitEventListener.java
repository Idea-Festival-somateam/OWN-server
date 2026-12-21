package com.example.own.event;

import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 트랜잭션이 커밋된 뒤에만 이벤트를 Redis로 보낸다. 롤백되면 이 메서드는 불리지 않는다.
 * 이때 못 보내도 Outbox 행이 남아 있어서 스케줄러가 다시 보낸다.
 */
@Component
class AfterCommitEventListener {

    private final OutboxRelay relay;

    AfterCommitEventListener(OutboxRelay relay) {
        this.relay = relay;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void onCommit(EventPublishRequested request) {
        relay.dispatch(request.eventId());
    }
}
