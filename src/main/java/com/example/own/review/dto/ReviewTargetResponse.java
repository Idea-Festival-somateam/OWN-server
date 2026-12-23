package com.example.own.review.dto;

import com.example.own.attendance.domain.AttendanceStatus;
import com.example.own.review.domain.LevelComparison;
import com.example.own.user.domain.Level;

/** 평가할 사람 한 명과 내가 그 사람에게 남긴 평가 */
public record ReviewTargetResponse(
        long userId,
        String nickname,
        String profileImageUrl,
        AttendanceStatus attendance,
        Level ownLevel,
        Mine review) {

    public record Mine(LevelComparison levelComparison, Integer performance, String comment) {
    }
}
