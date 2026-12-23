package com.example.own.video.dto;

import com.example.own.global.config.ClockConfig;
import com.example.own.user.domain.Sport;
import com.example.own.video.domain.VideoAnalysis;
import com.example.own.video.domain.VideoAnalysisStatus;
import com.example.own.video.domain.VideoFailureReason;
import com.example.own.video.domain.VideoMotion;
import java.time.OffsetDateTime;

/** GET /v1/ai/video-analyses/{analysisId} 응답 */
public record VideoAnalysisResponse(long analysisId, Sport sport, VideoMotion motion, String motionName,
                                    VideoAnalysisStatus status, VideoFailureReason failureReason,
                                    VideoResultResponse result, OffsetDateTime createdAt,
                                    OffsetDateTime finishedAt) {

    public static VideoAnalysisResponse from(VideoAnalysis a) {
        return new VideoAnalysisResponse(a.getId(), a.getSport(), a.getMotion(), a.getMotion().displayName(),
                a.getStatus(), a.getFailureReason(), VideoResultResponse.from(a),
                ClockConfig.toSeoul(a.getCreatedAt()),
                a.getFinishedAt() == null ? null : ClockConfig.toSeoul(a.getFinishedAt()));
    }
}
