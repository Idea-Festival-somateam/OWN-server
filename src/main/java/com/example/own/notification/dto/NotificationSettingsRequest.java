package com.example.own.notification.dto;

import jakarta.validation.constraints.NotNull;

/**
 * PUT /v1/me/notification-settings 요청. 일곱 칸을 모두 보낸다 (계약: GET과 같은 형식).
 * 필수 알림(participationConfirmed, scheduleChanged)을 false로 보내면 REQUIRED_NOTIFICATION.
 */
public record NotificationSettingsRequest(
        @NotNull Boolean participationConfirmed,
        @NotNull Boolean scheduleChanged,
        @NotNull Boolean postCancelled,
        @NotNull Boolean participationCancelled,
        @NotNull Boolean postClosed,
        @NotNull Boolean messageRequest,
        @NotNull Boolean chatBanner) {
}
