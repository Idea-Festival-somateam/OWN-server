package com.example.own.post.service;

import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 1분마다 마감·종료와 인원 부족 알림을 처리한다 (PRD 13장). 서버 1대 기준이라 분산 락은 쓰지 않는다.
 * 이 작업이 늦거나 실패해도 신청·조회 때 서버 시간으로 다시 판단한다 (FR-STATE-03, 10.3).
 */
@Component
class PostStateScheduler {

    private static final Logger log = LoggerFactory.getLogger(PostStateScheduler.class);

    private final PostStateService service;
    private final PostShortageService shortageService;
    private final Clock clock;

    PostStateScheduler(PostStateService service, PostShortageService shortageService, Clock clock) {
        this.shortageService = shortageService;
        this.service = service;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${own.post.state.poll-interval:PT1M}",
            initialDelayString = "${own.post.state.poll-interval:PT1M}")
    void run() {
        try {
            int changed = service.process(clock.instant());
            if (changed > 0) {
                log.info("모집글 자동 마감·종료 {}건", changed);
            }
        } catch (RuntimeException e) {
            // 스케줄러가 멈추지 않게 한다. 다음 주기에 다시 돈다
            log.error("모집글 자동 마감·종료 작업 실패", e);
        }
        try {
            int notified = shortageService.process(clock.instant());
            if (notified > 0) {
                log.info("인원 부족 알림 {}건", notified);
            }
        } catch (RuntimeException e) {
            log.error("인원 부족 알림 작업 실패", e);
        }
    }
}
