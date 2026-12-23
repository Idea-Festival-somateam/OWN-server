package com.example.own.video.dto;

import com.example.own.global.config.ClockConfig;
import com.example.own.user.domain.Level;
import com.example.own.user.domain.Sport;
import com.example.own.video.domain.ScoreAverage;
import com.example.own.video.domain.VideoAnalysis;
import com.example.own.video.domain.VideoMotion;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.stream.Collectors;

/** GET /v1/me/video-grades 응답 */
public record MyVideoGradesResponse(boolean consented, List<SportGrade> sports) {

    public record SportGrade(Sport sport, double average, Level level, List<MotionGrade> motions) {
    }

    public record MotionGrade(long analysisId, VideoMotion motion, String motionName, VideoResultResponse result,
                              OffsetDateTime finishedAt) {
    }

    /** @param latest 동작마다 최신 결과 하나. 최근에 분석한 순이고, 종목도 그 순서를 따른다 */
    public static MyVideoGradesResponse of(boolean consented, List<VideoAnalysis> latest) {
        return new MyVideoGradesResponse(consented, latest.stream()
                .collect(Collectors.groupingBy(VideoAnalysis::getSport, LinkedHashMap::new, Collectors.toList()))
                .entrySet().stream()
                .map(entry -> {
                    ScoreAverage average = ScoreAverage.of(
                            entry.getValue().stream().map(VideoAnalysis::getScores).toList());
                    return new SportGrade(entry.getKey(), average.rounded(), average.level(), entry.getValue().stream()
                            .map(a -> new MotionGrade(a.getId(), a.getMotion(), a.getMotion().displayName(),
                                    VideoResultResponse.from(a), ClockConfig.toSeoul(a.getFinishedAt())))
                            .toList());
                })
                .toList());
    }
}
