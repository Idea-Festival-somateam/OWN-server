package com.example.own.user.dto;

import com.example.own.attendance.dto.AttendanceSummary;
import com.example.own.review.dto.SportRecordResponse;
import com.example.own.user.domain.Gender;
import com.example.own.user.domain.PreferredTime;
import com.example.own.user.domain.Region;
import java.time.LocalDate;
import java.util.List;

/**
 * 내 정보 전체 (contracts/api/02-profile.md의 GET /v1/me).
 * 본인에게는 생년월일, 성별을 공개 설정과 상관없이 보여준다.
 * 프로필 수정·선호 조건 저장의 응답도 이 모양이다.
 */
public record MeResponse(
        long userId,
        String nickname,
        String profileImageUrl,
        String bio,
        LocalDate birthDate,
        Gender gender,
        VisibilityResponse visibility,
        List<Region> regions,
        List<SportPreferenceResponse> sports,
        List<PreferredTime> preferredTimes,
        AttendanceSummary attendance,
        List<SportRecordResponse> sportRecords,
        long followerCount,
        long followingCount,
        boolean onboardingCompleted) {
}
