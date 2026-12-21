package com.example.own.internal.dto;

import com.example.own.post.domain.PostStatus;

/**
 * GET /internal/v1/posts/{postId}/chat-membership (contracts/api/07-server-to-server.md, PRD BR-21).
 *
 * @param postStatus 서버 시간 기준의 모집글 상태
 * @param member     작성자이거나 확정 참가자면 true
 * @param role       AUTHOR, PARTICIPANT, NONE
 * @param readOnly   모임이 종료됨 (방은 읽기 전용으로 남는다)
 * @param closed     모집이 취소됨 (방을 닫고 목록에서 숨긴다)
 */
public record ChatMembershipResponse(long postId, PostStatus postStatus, boolean member, ChatRole role,
                                     boolean readOnly, boolean closed) {

    public enum ChatRole {
        AUTHOR, PARTICIPANT, NONE
    }
}
