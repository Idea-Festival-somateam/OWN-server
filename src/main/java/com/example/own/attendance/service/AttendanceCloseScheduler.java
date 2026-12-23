package com.example.own.attendance.service;

import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 1분마다 끝난 모임의 출석 기록을 요청하고, 기한이 지난 출석을 전원 출석으로 처리한다. 서버 1대 기준이라 분산 락은 쓰지 않는다.
 * 이 작업이 늦거나 실패해도 기록·조회·해체 때 서버 시간으로 다시 판단한다.
 */
@Component
class AttendanceCloseScheduler {

    private static final Logger log = LoggerFactory.getLogger(AttendanceCloseScheduler.class);

    private final AttendanceCloseService service;
    private final AttendanceRequestService requestService;
    private final Clock clock;

    AttendanceCloseScheduler(AttendanceCloseService service, AttendanceRequestService requestService, Clock clock) {
        this.service = service;
        this.requestService = requestService;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${own.attendance.close.poll-interval:PT1M}",
            initialDelayString = "${own.attendance.close.poll-interval:PT1M}")
    void run() {
        try {
            int closed = service.process(clock.instant());
            if (closed > 0) {
                log.info("자동 출석 처리 {}건", closed);
            }
        } catch (RuntimeException e) {
            // 스케줄러가 멈추지 않게 한다. 다음 주기에 다시 돈다
            log.error("자동 출석 처리 작업 실패", e);
        }
        try {
            int requested = requestService.process(clock.instant());
            if (requested > 0) {
                log.info("출석 기록 요청 {}건", requested);
            }
        } catch (RuntimeException e) {
            log.error("출석 기록 요청 작업 실패", e);
        }
    }
}
