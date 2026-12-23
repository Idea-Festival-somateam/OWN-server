package com.example.own.club.dto;

import com.example.own.club.domain.ClubJoinRequest;
import com.example.own.global.config.ClockConfig;
import com.example.own.user.domain.User;
import java.time.OffsetDateTime;

/** 클럽장과 운영진이 보는 가입 신청 목록의 항목 (contracts/api/09-club.md). 시각은 +09:00. */
public record ClubJoinRequestItemResponse(long requestId, Applicant user, OffsetDateTime createdAt,
                                          OffsetDateTime expiresAt) {

    public record Applicant(long userId, String nickname, String profileImageUrl) {
    }

    public static ClubJoinRequestItemResponse of(ClubJoinRequest request, User user) {
        return new ClubJoinRequestItemResponse(request.getId(),
                new Applicant(user.getId(), user.getNickname(), user.getProfileImageUrl()),
                ClockConfig.toSeoul(request.getCreatedAt()), ClockConfig.toSeoul(request.getExpiresAt()));
    }
}
