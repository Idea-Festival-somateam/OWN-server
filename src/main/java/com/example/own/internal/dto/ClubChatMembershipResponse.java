package com.example.own.internal.dto;

import java.time.OffsetDateTime;

/**
 * GET /internal/v1/clubs/{clubId}/chat-membership (contracts/api/07-server-to-server.md, PRD v2 BR-49).
 *
 * @param member 지금 클럽 멤버면 true
 * @param role   ClubRole 또는 NONE
 * @param timeoutUntil 이 방에서 메시지를 보낼 수 없는 끝 시각. 보낼 수 있거나 멤버가 아니면 null (PRD v2 BR-80)
 */
public record ClubChatMembershipResponse(long clubId, boolean member, String role, OffsetDateTime timeoutUntil) {
}
