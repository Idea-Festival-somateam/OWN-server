package com.example.own.moderation.dto;

import com.example.own.global.config.ClockConfig;
import com.example.own.moderation.domain.ReleaseRequestStatus;
import com.example.own.moderation.domain.TimeoutReleaseRequest;
import java.time.Instant;
import java.time.OffsetDateTime;

/** 요청한 사람이 보는 해제 요청 */
public record ReleaseRequestResponse(long requestId, long clubId, ReleaseRequestStatus status,
                                     OffsetDateTime createdAt) {

    public static ReleaseRequestResponse of(TimeoutReleaseRequest request, Instant now) {
        return new ReleaseRequestResponse(request.getId(), request.getClubId(), request.statusAt(now),
                ClockConfig.toSeoul(request.getCreatedAt()));
    }
}
