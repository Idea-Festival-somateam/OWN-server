package com.example.own.video.service;

import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.global.persistence.DeadlockRetry;
import com.example.own.user.domain.Sport;
import com.example.own.video.domain.VideoAnalysis;
import com.example.own.video.domain.VideoFailureReason;
import com.example.own.video.domain.VideoJudgement;
import com.example.own.video.domain.VideoMotion;
import com.example.own.video.dto.VideoAnalysisStartedResponse;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Semaphore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.task.TaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/** 영상 분석 시작과 실행 (PRD v2 BR-96~101). 사진은 어떻게 끝나든 바로 지운다. */
@Service
public class VideoAnalysisService {

    private static final Logger log = LoggerFactory.getLogger(VideoAnalysisService.class);

    private final VideoAnalysisRecords records;
    private final VideoJudge judge;
    private final TaskExecutor executor;
    /** 사진을 메모리에 들고 있어도 되는 분석 수. 사진을 옮기기 전에 자리를 잡아서 요청이 몰려도 메모리가 넘치지 않는다 */
    private final Semaphore slots;

    VideoAnalysisService(VideoAnalysisRecords records, VideoJudge judge,
                         @Qualifier(VideoExecutorConfig.NAME) TaskExecutor executor,
                         @Value("${own.video.threads:4}") int threads, @Value("${own.video.queue:4}") int queue) {
        this.slots = new Semaphore(threads + queue);
        this.records = records;
        this.judge = judge;
        this.executor = executor;
    }

    /**
     * 분석을 시작하고 바로 돌아온다. 지금 받을 수 없을 만큼 밀려 있으면 그 분석은 AI_ERROR로 끝난다.
     *
     * @throws BusinessException INVALID_REQUEST: 그 종목의 동작이 아님, VIDEO_CONSENT_REQUIRED,
     *                           그 밖에 {@link VideoFrames#from}
     */
    public VideoAnalysisStartedResponse start(long userId, Sport sport, VideoMotion motion, boolean consent,
                                              List<MultipartFile> files) {
        if (motion.sport() != sport) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
        records.requireConsent(userId, consent);
        VideoFrames.requireCount(files);
        if (!slots.tryAcquire()) {
            VideoAnalysis refused = records.start(userId, motion);
            VideoAnalysisStartedResponse started = VideoAnalysisStartedResponse.from(refused);
            refuse(refused.getId());
            return started;
        }
        VideoFrames frames = null;
        VideoAnalysis analysis;
        try {
            frames = VideoFrames.from(files);
            analysis = records.start(userId, motion);
        } catch (RuntimeException e) {
            release(frames);
            throw e;
        }
        VideoFrames held = frames;
        long analysisId = analysis.getId();
        VideoAnalysisStartedResponse started = VideoAnalysisStartedResponse.from(analysis);
        try {
            executor.execute(() -> analyze(analysisId, motion, held));
        } catch (RejectedExecutionException e) {
            release(held);
            refuse(analysisId);
        }
        return started;
    }

    private void refuse(long analysisId) {
        log.warn("영상 분석이 밀려서 받지 못했다 analysisId={}", analysisId);
        records.fail(analysisId, VideoFailureReason.AI_ERROR);
    }

    /** @param frames 사진을 옮기다 실패했으면 null */
    private void release(VideoFrames frames) {
        if (frames != null) {
            frames.wipe();
        }
        slots.release();
    }

    private void analyze(long analysisId, VideoMotion motion, VideoFrames frames) {
        try {
            VideoJudgement judgement;
            try {
                judgement = judge.judge(motion, frames);
            } finally {
                release(frames);
            }
            // 지우기와 겹쳐 교착으로 되돌려지면 저장만 다시 한다
            DeadlockRetry.run(() -> {
                records.finish(analysisId, judgement);
                return null;
            });
        } catch (VideoJudge.CannotJudgeException e) {
            log.info("영상을 분석하지 못했다 analysisId={} reason={}", analysisId, e.reason());
            records.fail(analysisId, e.reason());
        } catch (RuntimeException e) {
            log.error("영상 분석 중 오류 analysisId={}", analysisId, e);
            records.fail(analysisId, VideoFailureReason.AI_ERROR);
        }
    }
}
