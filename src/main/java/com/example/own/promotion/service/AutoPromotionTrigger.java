package com.example.own.promotion.service;

import com.example.own.post.service.PostShortageNotified;
import java.util.concurrent.RejectedExecutionException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskExecutor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 인원 부족 알림이 커밋되면 자동 홍보를 보낸다 (PRD v2 BR-93). AI를 기다리는 동안 1분마다 도는 마감·알림 작업이
 * 멈추지 않게 다른 스레드에서 보낸다. 보내기 전에 서버가 꺼지면 그 글의 자동 홍보는 나가지 않고, 작성자가 직접 보낼 수 있다.
 */
@Component
class AutoPromotionTrigger {

    private static final Logger log = LoggerFactory.getLogger(AutoPromotionTrigger.class);

    private final AutoPromotionService promotions;
    private final TaskExecutor executor;

    AutoPromotionTrigger(AutoPromotionService promotions,
                         @Qualifier(AutoPromotionExecutorConfig.NAME) TaskExecutor executor) {
        this.promotions = promotions;
        this.executor = executor;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void on(PostShortageNotified event) {
        try {
            executor.execute(() -> send(event.postId()));
        } catch (RejectedExecutionException e) {
            log.error("자동 홍보가 밀려서 보내지 못했다 postId={}", event.postId());
        }
    }

    private void send(long postId) {
        try {
            promotions.sendIfEnabled(postId);
        } catch (RuntimeException e) {
            log.error("자동 홍보 실패 postId={}", postId, e);
        }
    }
}
