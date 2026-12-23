package com.example.own.club.dto;

import com.example.own.club.domain.ClubJoinRequest;
import com.example.own.club.domain.ClubJoinRequestStatus;
import com.example.own.global.config.ClockConfig;
import java.time.OffsetDateTime;

/** 내 가입 신청 (contracts/api/09-club.md). 클럽 상세의 myJoinRequest와 가입 응답의 joinRequest가 같은 모양이다. 시각은 +09:00. */
public record MyJoinRequestResponse(long requestId, ClubJoinRequestStatus status, OffsetDateTime createdAt,
                                    OffsetDateTime expiresAt) {

    public static MyJoinRequestResponse of(ClubJoinRequest request) {
        return new MyJoinRequestResponse(request.getId(), request.getStatus(),
                ClockConfig.toSeoul(request.getCreatedAt()), ClockConfig.toSeoul(request.getExpiresAt()));
    }
}
