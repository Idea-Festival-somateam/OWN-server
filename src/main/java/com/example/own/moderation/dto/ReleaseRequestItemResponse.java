package com.example.own.moderation.dto;

import com.example.own.global.config.ClockConfig;
import com.example.own.moderation.domain.TimeoutReleaseRequest;
import com.example.own.user.domain.User;
import java.time.OffsetDateTime;

/** 클럽장이 보는 해제 요청 목록의 항목 */
public record ReleaseRequestItemResponse(long requestId, Requester user, String message, OffsetDateTime timeoutUntil,
                                         OffsetDateTime createdAt) {

    public record Requester(long userId, String nickname, String profileImageUrl) {

        static Requester of(User user) {
            return new Requester(user.getId(), user.getNickname(), user.getProfileImageUrl());
        }
    }

    public static ReleaseRequestItemResponse of(TimeoutReleaseRequest request, User user) {
        return new ReleaseRequestItemResponse(request.getId(), Requester.of(user), request.getMessage(),
                ClockConfig.toSeoul(request.getTimeoutUntil()), ClockConfig.toSeoul(request.getCreatedAt()));
    }
}
