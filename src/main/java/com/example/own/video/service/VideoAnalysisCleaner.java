package com.example.own.video.service;

import com.example.own.video.domain.VideoFailureReason;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 서버가 꺼지거나 저장에 실패해 '분석 중'으로 남은 분석을 실패로 끝낸다 (contracts/api/13-video-grade.md). */
@Component
class VideoAnalysisCleaner {

    private static final Logger log = LoggerFactory.getLogger(VideoAnalysisCleaner.class);
    /** 대기열이 가득 차도 이 안에는 끝난다. 대기열, 스레드 수, AI 제한 시간을 늘리면 같이 늘린다 */
    static final Duration STUCK_AFTER = Duration.ofMinutes(15);

    private final VideoAnalysisRecords records;
    private final Clock clock;
    private final Instant startedAt;

    VideoAnalysisCleaner(VideoAnalysisRecords records, Clock clock) {
        this.records = records;
        this.clock = clock;
        // created_at이 초 단위라, 켜진 직후에 시작한 분석을 끝내지 않게 맞춘다
        this.startedAt = clock.instant().truncatedTo(ChronoUnit.SECONDS);
    }

    /** 서버는 하나만 돈다. 켜지기 전에 시작한 분석은 사진이 사라져서 이어 갈 수 없다 */
    @EventListener(ApplicationReadyEvent.class)
    void onStart() {
        runQuietly(startedAt);
    }

    @Scheduled(fixedDelayString = "${own.video.clean.poll-interval:PT1M}",
            initialDelayString = "${own.video.clean.poll-interval:PT1M}")
    void run() {
        runQuietly(clock.instant().minus(STUCK_AFTER));
    }

    private void runQuietly(Instant before) {
        try {
            int failed = failUnfinished(before);
            if (failed > 0) {
                log.info("끝내지 못한 영상 분석 {}건을 실패로 바꿨다", failed);
            }
        } catch (RuntimeException e) {
            // 서버와 스케줄러가 멈추지 않게 한다. 다음 주기에 다시 돈다
            log.error("끝내지 못한 영상 분석 정리 실패", e);
        }
    }

    int failUnfinished(Instant before) {
        var ids = records.unfinishedBefore(before);
        int failed = 0;
        for (long id : ids) {
            try {
                records.fail(id, VideoFailureReason.AI_ERROR);
                failed++;
            } catch (RuntimeException e) {
                // 한 건이 나머지를 막지 않게 한다. 다음 주기에 다시 한다
                log.error("영상 분석을 실패로 바꾸지 못했다 analysisId={}", id, e);
            }
        }
        return failed;
    }
}
