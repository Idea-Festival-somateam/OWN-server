package com.example.own.video.service;

import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.notification.service.NotificationMessage;
import com.example.own.notification.service.NotificationSender;
import com.example.own.user.repository.UserRepository;
import com.example.own.video.domain.VideoAnalysis;
import com.example.own.video.domain.VideoConsent;
import com.example.own.video.domain.VideoFailureReason;
import com.example.own.video.domain.VideoJudgement;
import com.example.own.video.domain.VideoMotion;
import com.example.own.video.repository.VideoAnalysisRepository;
import com.example.own.video.repository.VideoConsentRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.function.BiConsumer;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 분석 기록의 짧은 트랜잭션들. AI를 기다리는 동안에는 트랜잭션을 열지 않는다. */
@Service
class VideoAnalysisRecords {

    private final VideoAnalysisRepository analyses;
    private final VideoConsentRepository consents;
    private final UserRepository users;
    private final NotificationSender notifications;
    private final Clock clock;

    VideoAnalysisRecords(VideoAnalysisRepository analyses, VideoConsentRepository consents, UserRepository users,
                         NotificationSender notifications, Clock clock) {
        this.analyses = analyses;
        this.consents = consents;
        this.users = users;
        this.notifications = notifications;
        this.clock = clock;
    }

    /** @throws BusinessException VIDEO_CONSENT_REQUIRED: 동의한 적이 없고 이번에도 동의하지 않음 */
    @Transactional(readOnly = true)
    public void requireConsent(long userId, boolean consent) {
        if (!consent && !consents.existsById(userId)) {
            throw new BusinessException(ErrorCode.VIDEO_CONSENT_REQUIRED);
        }
    }

    /** 분석을 시작했다고 남긴다. 처음 동의했으면 동의한 시간도 남긴다 (BR-109). */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public VideoAnalysis start(long userId, VideoMotion motion) {
        // 처음 보낸 요청이 겹쳐도 동의 기록을 한 번만 남긴다
        users.findByIdForUpdate(userId).orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        Instant now = now();
        if (!consents.existsById(userId)) {
            consents.save(new VideoConsent(userId, now));
        }
        return analyses.save(new VideoAnalysis(userId, motion, now));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void finish(long analysisId, VideoJudgement judgement) {
        close(analysisId, (analysis, now) -> {
            analysis.finish(judgement, now);
            notifications.send(NotificationMessage.videoAnalyzed(analysis.getUserId(), analysisId,
                    analysis.getSport(), analysis.getMotion().displayName()));
        });
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void fail(long analysisId, VideoFailureReason reason) {
        close(analysisId, (analysis, now) -> {
            analysis.fail(reason, now);
            notifications.send(NotificationMessage.videoAnalysisFailed(analysis.getUserId(), analysisId, reason));
        });
    }

    @Transactional(readOnly = true)
    public List<Long> unfinishedBefore(Instant before) {
        return analyses.findUnfinished(before);
    }

    /** 이미 끝난 분석은 바꾸지 않는다. 그래서 알림도 한 번만 간다 */
    private void close(long analysisId, BiConsumer<VideoAnalysis, Instant> change) {
        analyses.findByIdForUpdate(analysisId).filter(VideoAnalysis::isAnalyzing)
                .ifPresent(analysis -> change.accept(analysis, now()));
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.SECONDS);
    }
}
