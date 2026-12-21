package com.example.own.event;

import java.util.concurrent.RejectedExecutionException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskExecutor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 트랜잭션이 커밋된 뒤에만 이벤트를 Redis로 보낸다. 롤백되면 이 메서드는 불리지 않는다.
 * 발행은 요청 스레드가 아니라 전용 Executor에서 한다. 요청은 Redis를 기다리지 않고, 요청의 DB 커넥션도
 * 붙잡지 않는다. 이때 못 보내도 Outbox 행이 남아 있어서 스케줄러가 다시 보낸다.
 */
@Component
class AfterCommitEventListener {

    private static final Logger log = LoggerFactory.getLogger(AfterCommitEventListener.class);

    private final OutboxRelay relay;
    private final TaskExecutor executor;

    AfterCommitEventListener(OutboxRelay relay, @Qualifier(EventExecutorConfig.NAME) TaskExecutor executor) {
        this.relay = relay;
        this.executor = executor;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void onCommit(EventPublishRequested request) {
        String eventId = request.eventId();
        try {
            executor.execute(() -> dispatch(eventId));
        } catch (RejectedExecutionException e) {
            // Outbox 행이 남아 있어 스케줄러가 다시 보낸다
            log.warn("이벤트 발행 대기열이 가득 차 스케줄러에 맡긴다 eventId={}", eventId);
        }
    }

    private void dispatch(String eventId) {
        try {
            relay.dispatch(eventId);
        } catch (RuntimeException e) {
            log.warn("이벤트 발행 실패, 스케줄러가 다시 보낸다 eventId={}", eventId, e);
        }
    }
}
