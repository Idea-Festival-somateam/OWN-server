package com.example.own.event;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 트랜잭션이 커밋된 뒤에만 이벤트를 Redis로 보낸다. 롤백되면 이 메서드는 불리지 않는다.
 * 발행이 실패해도 이미 커밋된 업무는 되돌리지 않는다. 실패는 로그로 남긴다.
 */
@Component
class AfterCommitEventListener {

    private static final Logger log = LoggerFactory.getLogger(AfterCommitEventListener.class);

    private final RedisEventSender sender;

    AfterCommitEventListener(RedisEventSender sender) {
        this.sender = sender;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void onCommit(EventPublishRequested request) {
        OwnEvent event = request.event();
        try {
            sender.send(event);
        } catch (RuntimeException e) {
            // payload에 개인정보가 있을 수 있어 eventId와 type만 남긴다
            log.error("이벤트 발행 실패 eventId={} type={}", event.eventId(), event.type(), e);
        }
    }
}
