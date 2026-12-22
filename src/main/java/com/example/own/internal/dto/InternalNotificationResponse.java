package com.example.own.internal.dto;

/** POST /internal/v1/notifications 응답. 받는 사람이 메시지 요청 알림을 꺼 두었으면 null */
public record InternalNotificationResponse(Long notificationId) {
}
