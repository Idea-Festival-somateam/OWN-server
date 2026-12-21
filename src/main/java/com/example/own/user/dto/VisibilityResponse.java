package com.example.own.user.dto;

import com.example.own.user.domain.User;

/** 성별·나이대·활동 지역 공개 여부 (contracts/api/02-profile.md, PRD BR-16). */
public record VisibilityResponse(boolean genderPublic, boolean agePublic, boolean regionPublic) {

    public static VisibilityResponse from(User user) {
        return new VisibilityResponse(user.isGenderPublic(), user.isAgePublic(), user.isRegionPublic());
    }
}
