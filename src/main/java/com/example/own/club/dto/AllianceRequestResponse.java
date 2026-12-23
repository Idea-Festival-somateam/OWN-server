package com.example.own.club.dto;

import com.example.own.club.domain.AllianceRequestStatus;
import com.example.own.club.domain.Club;
import com.example.own.club.domain.ClubAllianceRequest;
import com.example.own.global.config.ClockConfig;
import java.time.Instant;
import java.time.OffsetDateTime;

/** 연합 요청 (contracts/api/09-club.md). club은 보낸 요청이든 받은 요청이든 상대 클럽이다. */
public record AllianceRequestResponse(long requestId, ClubSummaryResponse club, AllianceRequestStatus status,
                                      OffsetDateTime createdAt, OffsetDateTime expiresAt) {

    public static AllianceRequestResponse of(ClubAllianceRequest request, Club partner, Instant now) {
        return new AllianceRequestResponse(request.getId(), ClubSummaryResponse.of(partner), request.statusAt(now),
                ClockConfig.toSeoul(request.getCreatedAt()), ClockConfig.toSeoul(request.getExpiresAt()));
    }
}
