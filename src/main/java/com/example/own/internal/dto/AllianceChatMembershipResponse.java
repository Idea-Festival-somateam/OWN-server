package com.example.own.internal.dto;

import java.time.OffsetDateTime;

/**
 * GET /internal/v1/alliances/{allianceId}/chat-membership (contracts/api/07-server-to-server.md, PRD v2 BR-52).
 *
 * @param member 두 클럽 중 하나의 클럽장이나 운영진이면 true
 * @param timeoutUntil 이 방에서 메시지를 보낼 수 없는 끝 시각. 보낼 수 있거나 멤버가 아니면 null (PRD v2 BR-80)
 */
public record AllianceChatMembershipResponse(long allianceId, boolean member, OffsetDateTime timeoutUntil) {
}
