package com.example.own.internal.dto;

import com.example.own.post.domain.PostStatus;
import java.time.OffsetDateTime;

/**
 * GET /internal/v1/posts/{postId}/summary: 채팅방 목록의 모임 정보 (contracts/api/07-server-to-server.md).
 *
 * @param startAt +09:00
 * @param status  서버 시간 기준의 모집글 상태
 */
public record InternalPostSummaryResponse(long postId, long authorId, String title, OffsetDateTime startAt,
                                          PostStatus status) {
}
