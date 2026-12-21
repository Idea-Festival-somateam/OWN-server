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
 * 발행은 요청 스레드가 아니라 전용 Executor에서 한다. Redis가 느려도 요청이 멈추거나 DB 커넥션을
 * 붙잡지 않는다. 발행이 실패해도 이미 커밋된 업무는 되돌리지 않는다. 실패는 로그로 남긴다.
 */
@Component
class AfterCommitEventListener {

    private static final Logger log = LoggerFactory.getLogger(AfterCommitEventListener.class);

    private final RedisEventSender sender;
    private final TaskExecutor executor;

    AfterCommitEventListener(RedisEventSender sender, @Qualifier(EventExecutorConfig.NAME) TaskExecutor executor) {
        this.sender = sender;
        this.executor = executor;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void onCommit(EventPublishRequested request) {
        OwnEvent event = request.event();
        try {
            executor.execute(() -> send(event));
        } catch (RejectedExecutionException e) {
            log.error("이벤트 발행 대기열이 가득 참 eventId={} type={}", event.eventId(), event.type(), e);
        }
    }

    private void send(OwnEvent event) {
        try {
            sender.send(event);
        } catch (RuntimeException e) {
            // payload에 개인정보가 있을 수 있어 eventId와 type만 남긴다
            log.error("이벤트 발행 실패 eventId={} type={}", event.eventId(), event.type(), e);
        }
    }
}
