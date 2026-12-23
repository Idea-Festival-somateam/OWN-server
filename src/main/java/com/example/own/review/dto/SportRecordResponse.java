package com.example.own.review.dto;

import com.example.own.user.domain.Level;
import com.example.own.user.domain.Sport;
import com.example.own.video.dto.VideoGradeResponse;

/** 프로필의 종목별 경기 기록 (contracts/api/02-profile.md의 '경기 기록') */
public record SportRecordResponse(
        Sport sport,
        String sportOther,
        Level ownLevel,
        int ratedGameCount,
        Double performanceAverage,
        GameResultResponse.LevelCounts levelComparison,
        int mvpCount,
        VideoGradeResponse videoGrade) {
}
