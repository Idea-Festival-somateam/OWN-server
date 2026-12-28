package com.example.own.attendance.dto;

import java.time.OffsetDateTime;

/** @param expiresAt 이때까지 찍을 수 있다 (모임 종료 시간) */
public record QrResponse(String token, OffsetDateTime expiresAt) {
}
