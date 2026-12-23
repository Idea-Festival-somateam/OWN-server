package com.example.own.post.dto;

import com.example.own.attendance.dto.AttendanceSummary;

/**
 * GET /v1/posts/{postId}/participants의 항목 (contracts/api/03-posts.md).
 *
 * @param attendance 모집글 작성자가 볼 때만 있다. 다른 사람이 보면 null (PRD v2 BR-67)
 */
public record PostParticipantResponse(long userId, String nickname, String profileImageUrl, boolean isAuthor,
                                      AttendanceSummary attendance) {
}
