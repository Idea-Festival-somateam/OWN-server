package com.example.own.video.domain;

import java.util.List;

/** AI가 매긴 결과. 등급은 여기 없다. 서버가 점수로 정한다 (PRD v2 BR-98) */
public record VideoJudgement(VideoScores scores, VideoConfidence confidence, List<String> strengths,
                             List<String> improvements) {
}
