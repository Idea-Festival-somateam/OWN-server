package com.example.own.event;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Outbox 행을 Redis로 발행한다. 커밋 직후 한 번, 실패하거나 구독자가 0이면 스케줄러가 같은 eventId로 다시 보낸다.
 * 발행이 실패해도 이미 커밋된 업무는 되돌리지 않는다. 실패는 로그로 남긴다.
 */
@Component
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private final OutboxEventRepository repository;
    private final RedisEventSender sender;
    private final TransactionTemplate tx;
    private final OutboxProperties properties;
    private final Clock clock;

    OutboxRelay(OutboxEventRepository repository, RedisEventSender sender, PlatformTransactionManager txManager,
                OutboxProperties properties, Clock clock) {
        this.repository = repository;
        this.sender = sender;
        // 커밋 직후(AFTER_COMMIT)에는 바깥 트랜잭션이 아직 남아 있어서, 새 트랜잭션으로 분리하지 않으면 기록이 저장되지 않는다
        this.tx = new TransactionTemplate(txManager);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.properties = properties;
        this.clock = clock;
    }

    /** 커밋 직후 호출한다. */
    void dispatch(String eventId) {
        OutboxEvent row = repository.findByEventId(eventId).orElse(null);
        if (row == null) {
            log.error("Outbox 행이 없다 eventId={}", eventId);
            return;
        }
        send(row);
    }

    /** 아직 받은 구독자가 없는 이벤트를 같은 eventId로 다시 발행한다. */
    @Scheduled(fixedDelayString = "${own.event.outbox.poll-interval:PT10S}")
    public void retryPending() {
        List<OutboxEvent> due = repository.findTop100ByStatusAndNextAttemptAtLessThanEqualOrderByIdAsc(
                OutboxStatus.PENDING, Instant.now(clock));
        for (OutboxEvent row : due) {
            try {
                if (!send(row)) {
                    // Redis에 닿지 않는다. 남은 행도 같은 대기 시간만 쓰게 되므로 이번 주기는 멈춘다
                    log.warn("Redis 발행 실패로 이번 재발행 주기를 멈춘다");
                    return;
                }
            } catch (RuntimeException e) {
                // 한 행의 실패가 나머지 행을 막지 않게 한다. 다음 주기에 다시 시도된다
                log.error("Outbox 처리 실패 eventId={} type={}", row.getEventId(), row.getType(), e);
            }
        }
    }

    /** Redis 명령이 예외 없이 끝났으면 true. 구독자가 없어도 true다. */
    private boolean send(OutboxEvent row) {
        if (row.getStatus() != OutboxStatus.PENDING) {
            return true;
        }
        boolean received;
        boolean redisReachable = true;
        try {
            received = sender.send(row.getMessage()) > 0;
        } catch (RuntimeException e) {
            // payload에 개인정보가 있을 수 있어 eventId와 type만 남긴다
            log.warn("이벤트 발행 실패 eventId={} type={}", row.getEventId(), row.getType(), e);
            received = false;
            redisReachable = false;
        }
        record(row.getId(), received);
        return redisReachable;
    }

    private void record(Long id, boolean received) {
        tx.executeWithoutResult(status -> repository.findById(id).filter(r -> r.getStatus() == OutboxStatus.PENDING).ifPresent(row -> {
            Instant now = Instant.now(clock);
            if (received) {
                row.markPublished(now);
                return;
            }
            row.markAttemptFailed(now.plus(properties.retryInterval()), properties.maxAttempts());
            if (row.getStatus() == OutboxStatus.FAILED) {
                log.error("이벤트를 받은 구독자가 없어 포기한다 eventId={} type={} attempts={}",
                        row.getEventId(), row.getType(), row.getAttempts());
            }
        }));
    }
}
