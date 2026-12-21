package com.example.own.mypage.dto;

import com.example.own.participation.domain.ParticipationStatus;
import com.example.own.post.dto.PostSummaryResponse;

/**
 * 내 참가 모임 한 건 (contracts/api/05-mypage-notification.md의 GET /v1/me/participations).
 * chatRoomId는 채팅 테이블을 Nest만 써서 Spring이 알 수 없으므로 항상 null이다 (참가 신청·상세 조회와 같다).
 */
public record MyParticipationResponse(long participationId, ParticipationStatus status, PostSummaryResponse post,
                                      Long chatRoomId) {
}
