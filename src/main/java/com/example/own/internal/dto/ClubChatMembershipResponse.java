package com.example.own.internal.dto;

/**
 * GET /internal/v1/clubs/{clubId}/chat-membership (contracts/api/07-server-to-server.md, PRD v2 BR-49).
 *
 * @param member 지금 클럽 멤버면 true
 * @param role   ClubRole 또는 NONE
 */
public record ClubChatMembershipResponse(long clubId, boolean member, String role) {
}
