package com.example.own.participation.dto;

import com.example.own.participation.domain.ParticipationStatus;

/** 참가 취소 응답 (contracts/api/03-posts.md DELETE /v1/posts/{postId}/participations/me). */
public record ParticipationCancelResponse(ParticipationStatus status, ParticipationResponse.PostInfo post) {
}
