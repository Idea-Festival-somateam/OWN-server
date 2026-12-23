package com.example.own.club.service;

import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 1분마다 기한이 지난 가입 신청을 만료시킨다. 서버 1대 기준이라 분산 락은 쓰지 않는다.
 * 이 작업이 늦거나 실패해도 신청·승인·조회 때 서버 시간으로 다시 판단한다.
 */
@Component
class ClubJoinRequestExpiryScheduler {

    private static final Logger log = LoggerFactory.getLogger(ClubJoinRequestExpiryScheduler.class);

    private final ClubJoinRequestExpiryService service;
    private final Clock clock;

    ClubJoinRequestExpiryScheduler(ClubJoinRequestExpiryService service, Clock clock) {
        this.service = service;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${own.club.join-request.poll-interval:PT1M}",
            initialDelayString = "${own.club.join-request.poll-interval:PT1M}")
    void run() {
        try {
            int expired = service.process(clock.instant());
            if (expired > 0) {
                log.info("클럽 가입 신청 만료 {}건", expired);
            }
        } catch (RuntimeException e) {
            // 스케줄러가 멈추지 않게 한다. 다음 주기에 다시 돈다
            log.error("클럽 가입 신청 만료 작업 실패", e);
        }
    }
}
