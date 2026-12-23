package com.example.own.user.dto;

import com.example.own.attendance.dto.AttendanceSummary;
import com.example.own.review.dto.SportRecordResponse;
import com.example.own.user.domain.Gender;
import com.example.own.user.domain.Region;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/**
 * 다른 사람 공개 프로필 (contracts/api/00-common.md의 UserPublic, 02-profile.md의 GET /v1/users/{userId}).
 * gender, ageGroup, regions는 본인이 비공개로 하면 null이다 (PRD BR-16). 이메일, 생년월일은 절대 넣지 않는다.
 *
 * @param ageGroup   10살 단위 나이대 (10 = 10대)
 * @param attendance 공개 설정과 상관없이 누구나 본다 (PRD v2 BR-67)
 */
public record UserPublicResponse(
        long userId,
        String nickname,
        String profileImageUrl,
        String bio,
        List<Region> regions,
        List<SportPreferenceResponse> sports,
        Gender gender,
        Integer ageGroup,
        AttendanceSummary attendance,
        List<SportRecordResponse> sportRecords,
        long followerCount,
        long followingCount,
        @JsonProperty("isFollowing") boolean isFollowing) {
}
