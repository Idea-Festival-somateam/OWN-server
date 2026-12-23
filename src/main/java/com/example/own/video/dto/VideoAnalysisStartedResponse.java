package com.example.own.video.dto;

import com.example.own.global.config.ClockConfig;
import com.example.own.user.domain.Sport;
import com.example.own.video.domain.VideoAnalysis;
import com.example.own.video.domain.VideoAnalysisStatus;
import com.example.own.video.domain.VideoMotion;
import java.time.OffsetDateTime;

/** POST /v1/ai/video-analyses 응답 */
public record VideoAnalysisStartedResponse(long analysisId, Sport sport, VideoMotion motion,
                                           VideoAnalysisStatus status, OffsetDateTime createdAt) {

    public static VideoAnalysisStartedResponse from(VideoAnalysis a) {
        return new VideoAnalysisStartedResponse(a.getId(), a.getSport(), a.getMotion(), a.getStatus(),
                ClockConfig.toSeoul(a.getCreatedAt()));
    }
}
