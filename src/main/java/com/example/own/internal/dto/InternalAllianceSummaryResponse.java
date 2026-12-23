package com.example.own.internal.dto;

import java.util.List;

/** GET /internal/v1/alliances/{allianceId}/summary: 채팅방 목록의 연합 정보 (contracts/api/07-server-to-server.md). */
public record InternalAllianceSummaryResponse(long allianceId, List<InternalClubSummaryResponse> clubs) {
}
