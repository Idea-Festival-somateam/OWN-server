package com.example.own.internal.dto;

/**
 * GET /internal/v1/direct-chat/permission 응답 (contracts/api/07-server-to-server.md). 허용이면 reason은 null.
 */
public record DirectChatPermissionResponse(boolean allowed, DeniedReason reason) {

    public enum DeniedReason {
        /** 두 사람이 어느 쪽으로든 차단 관계 (BR-25) */
        BLOCKED,
        /** 어느 한쪽이 없거나 탈퇴한 회원 */
        USER_WITHDRAWN
    }

    public static DirectChatPermissionResponse allow() {
        return new DirectChatPermissionResponse(true, null);
    }

    public static DirectChatPermissionResponse deny(DeniedReason reason) {
        return new DirectChatPermissionResponse(false, reason);
    }
}
