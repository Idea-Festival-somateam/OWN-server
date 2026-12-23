package com.example.own.moderation.dto;

import com.example.own.global.config.ClockConfig;
import com.example.own.moderation.domain.ReleaseRequestStatus;
import com.example.own.moderation.domain.TimeoutReleaseRequest;
import com.example.own.moderation.dto.ReleaseRequestItemResponse.Requester;
import com.example.own.user.domain.User;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 해제 요청 상세
 *
 * @param flagged 이 타임아웃을 받게 한 글. 걸린 지 30일이 지났으면 빈 목록
 */
public record ReleaseRequestDetailResponse(long requestId, Requester user, String message, OffsetDateTime timeoutUntil,
                                           OffsetDateTime createdAt, ReleaseRequestStatus status,
                                           List<FlaggedContentResponse> flagged) {

    public static ReleaseRequestDetailResponse of(TimeoutReleaseRequest request, User user, Instant now,
                                                  List<FlaggedContentResponse> flagged) {
        return new ReleaseRequestDetailResponse(request.getId(), Requester.of(user), request.getMessage(),
                ClockConfig.toSeoul(request.getTimeoutUntil()), ClockConfig.toSeoul(request.getCreatedAt()),
                request.statusAt(now), flagged);
    }
}
