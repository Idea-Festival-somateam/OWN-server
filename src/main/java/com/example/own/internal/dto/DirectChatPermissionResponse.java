package com.example.own.internal.dto;

import java.time.OffsetDateTime;

/**
 * GET /internal/v1/direct-chat/permission 응답 (contracts/api/07-server-to-server.md). 허용이면 reason은 null.
 *
 * @param timeoutUntil userId의 타임아웃이 끝나는 시각. 타임아웃이 아니면 null. allowed와 상관없다 (PRD v2 BR-80)
 */
public record DirectChatPermissionResponse(boolean allowed, DeniedReason reason, OffsetDateTime timeoutUntil) {

    public enum DeniedReason {
        /** 두 사람이 어느 쪽으로든 차단 관계 (BR-25) */
        BLOCKED,
        /** 어느 한쪽이 없거나 탈퇴한 회원 */
        USER_WITHDRAWN
    }

    public static DirectChatPermissionResponse allow(OffsetDateTime timeoutUntil) {
        return new DirectChatPermissionResponse(true, null, timeoutUntil);
    }

    public static DirectChatPermissionResponse deny(DeniedReason reason, OffsetDateTime timeoutUntil) {
        return new DirectChatPermissionResponse(false, reason, timeoutUntil);
    }
}
