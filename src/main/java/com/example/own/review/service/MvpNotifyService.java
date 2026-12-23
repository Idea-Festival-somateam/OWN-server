package com.example.own.review.service;

import com.example.own.attendance.domain.AttendancePolicy;
import com.example.own.attendance.repository.AttendanceSheetRepository;
import java.time.Clock;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/** 1분마다 평가 기한이 끝난 경기의 MVP에게 알린다 (PRD v2 BR-108). 서버 1대 기준이라 분산 락은 쓰지 않는다. */
@Service
public class MvpNotifyService {

    private static final Logger log = LoggerFactory.getLogger(MvpNotifyService.class);

    /** 한 번에 처리하는 최대 개수. 넘치면 다음 주기에 이어서 처리한다. */
    static final int BATCH_SIZE = 500;

    private final AttendanceSheetRepository sheets;
    private final MvpNotifier notifier;
    private final Clock clock;

    MvpNotifyService(AttendanceSheetRepository sheets, MvpNotifier notifier, Clock clock) {
        this.sheets = sheets;
        this.notifier = notifier;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${own.review.mvp.poll-interval:PT1M}",
            initialDelayString = "${own.review.mvp.poll-interval:PT1M}")
    void run() {
        try {
            int notified = process(clock.instant());
            if (notified > 0) {
                log.info("MVP 알림 {}명", notified);
            }
        } catch (RuntimeException e) {
            // 스케줄러가 멈추지 않게 한다. 다음 주기에 다시 돈다
            log.error("MVP 알림 작업 실패", e);
        }
    }

    /**
     * @param now 서버 시간
     * @return 알린 사람의 수
     */
    public int process(Instant now) {
        int notified = 0;
        for (long postId : sheets.findPostIdsToNotifyMvp(now.minus(AttendancePolicy.REVIEW_PERIOD),
                PageRequest.of(0, BATCH_SIZE))) {
            try {
                notified += notifier.notify(postId, now);
            } catch (RuntimeException e) {
                // 한 경기의 실패가 나머지를 막지 않는다. 다음 주기에 다시 시도한다
                log.error("MVP 알림 실패 postId={}", postId, e);
            }
        }
        return notified;
    }
}
