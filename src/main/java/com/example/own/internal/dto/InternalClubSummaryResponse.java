package com.example.own.internal.dto;

/**
 * GET /internal/v1/clubs/{clubId}/summary: 채팅방 목록의 클럽 정보 (contracts/api/07-server-to-server.md).
 *
 * @param imageUrl 사진이 없으면 null
 */
public record InternalClubSummaryResponse(long clubId, String name, String imageUrl) {
}
