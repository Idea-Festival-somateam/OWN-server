package com.example.own.internal.dto;

/**
 * GET /internal/v1/alliances/{allianceId}/chat-membership (contracts/api/07-server-to-server.md, PRD v2 BR-52).
 *
 * @param member 두 클럽 중 하나의 클럽장이나 운영진이면 true
 */
public record AllianceChatMembershipResponse(long allianceId, boolean member) {
}
