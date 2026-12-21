package com.example.own.participation.dto;

import com.example.own.participation.domain.ParticipationStatus;
import com.example.own.post.domain.ClosedReason;
import com.example.own.post.domain.PostStatus;

/** 참가 신청 응답 (contracts/api/03-posts.md POST /v1/posts/{postId}/participations). */
public record ParticipationResponse(long participationId, ParticipationStatus status, PostInfo post, Long chatRoomId) {

    /** 참가 뒤 모집글의 상태. 서버 시간 기준으로 맞춘 값이다. */
    public record PostInfo(long postId, PostStatus status, ClosedReason closedReason, int confirmedCount, int capacity) {
    }

    /** @param created 새로 확정됐으면 true(201), 이미 확정돼 있던 참가를 다시 알려 주는 것이면 false(200) */
    public record Result(ParticipationResponse body, boolean created) {
    }
}
