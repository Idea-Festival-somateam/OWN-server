package com.example.own.internal.dto;

import com.example.own.notification.domain.NotificationType;
import jakarta.validation.constraints.NotNull;

/**
 * POST /internal/v1/notifications 요청 (contracts/api/07-server-to-server.md).
 * type은 MESSAGE_REQUEST_RECEIVED, MESSAGE_REQUEST_ACCEPTED만 받는다. actorUserId는 요청을 보낸(받음) 또는 수락한(수락됨) 사람.
 */
public record InternalNotificationRequest(
        @NotNull Long userId,
        @NotNull NotificationType type,
        @NotNull Long requestId,
        @NotNull Long actorUserId) {
}
