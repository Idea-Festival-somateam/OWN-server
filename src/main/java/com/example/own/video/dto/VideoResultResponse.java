package com.example.own.video.dto;

import com.example.own.user.domain.Level;
import com.example.own.video.domain.ScoreAverage;
import com.example.own.video.domain.VideoAnalysis;
import com.example.own.video.domain.VideoConfidence;
import com.example.own.video.domain.VideoScores;
import java.util.List;

/** 분석 결과. 본인에게만 준다 (PRD v2 BR-107) */
public record VideoResultResponse(VideoScores scores, double average, Level level, VideoConfidence confidence,
                                  List<String> strengths, List<String> improvements) {

    /** @return 끝나지 않았거나 실패한 분석이면 null */
    static VideoResultResponse from(VideoAnalysis a) {
        VideoScores scores = a.getScores();
        if (scores == null) {
            return null;
        }
        ScoreAverage average = ScoreAverage.of(List.of(scores));
        return new VideoResultResponse(scores, average.rounded(), average.level(), a.getConfidence(),
                a.getStrengths(), a.getImprovements());
    }
}
