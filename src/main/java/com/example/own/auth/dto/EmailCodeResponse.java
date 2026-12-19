package com.example.own.auth.dto;

import java.time.OffsetDateTime;

public record EmailCodeResponse(OffsetDateTime expiresAt, OffsetDateTime resendAvailableAt) {
}
