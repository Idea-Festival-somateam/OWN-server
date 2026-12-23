package com.example.own.moderation.service;

import com.example.own.moderation.domain.FlaggedContent;
import com.example.own.moderation.domain.ModeratedMessage;
import com.example.own.moderation.repository.FlaggedContentRepository;
import com.example.own.moderation.repository.ModeratedMessageRepository;
import java.time.Clock;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 30일이 지난 걸린 글 원문(PRD v2 BR-85)과 채팅 검사 결과를 지운다. 늦어져도 조회할 때는 지난 원문을 주지 않는다. */
@Component
class ModerationPurgeScheduler {

    private static final Logger log = LoggerFactory.getLogger(ModerationPurgeScheduler.class);

    private final FlaggedContentRepository contents;
    private final ModeratedMessageRepository messages;
    private final Clock clock;

    ModerationPurgeScheduler(FlaggedContentRepository contents, ModeratedMessageRepository messages, Clock clock) {
        this.contents = contents;
        this.messages = messages;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${own.moderation.purge.poll-interval:PT10M}",
            initialDelayString = "${own.moderation.purge.poll-interval:PT10M}")
    void run() {
        Instant now = clock.instant();
        try {
            int purged = contents.purge(now.minus(FlaggedContent.KEEP_FOR));
            if (purged > 0) {
                log.info("보관 기간이 지난 걸린 글 {}건 삭제", purged);
            }
            messages.purge(now.minus(ModeratedMessage.KEEP_FOR));
        } catch (RuntimeException e) {
            // 스케줄러가 멈추지 않게 한다. 다음 주기에 다시 돈다
            log.error("걸린 글 삭제 작업 실패", e);
        }
    }
}
