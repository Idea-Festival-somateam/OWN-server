package com.example.own.grade.service;

import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 1분마다 평가 기한이 끝난 경기를 OWN 등급에 반영한다. 서버 1대 기준이라 분산 락은 쓰지 않는다.
 * 이 작업이 늦거나 실패하면 등급이 늦게 바뀔 뿐이고, 다음 주기에 이어서 처리한다.
 */
@Component
class OwnLevelScheduler {

    private static final Logger log = LoggerFactory.getLogger(OwnLevelScheduler.class);

    private final OwnLevelService service;
    private final Clock clock;

    OwnLevelScheduler(OwnLevelService service, Clock clock) {
        this.service = service;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${own.grade.poll-interval:PT1M}",
            initialDelayString = "${own.grade.poll-interval:PT1M}")
    void run() {
        try {
            int applied = service.process(clock.instant());
            if (applied > 0) {
                log.info("OWN 등급 반영 {}건", applied);
            }
        } catch (RuntimeException e) {
            // 스케줄러가 멈추지 않게 한다. 다음 주기에 다시 돈다
            log.error("OWN 등급 반영 작업 실패", e);
        }
    }
}
