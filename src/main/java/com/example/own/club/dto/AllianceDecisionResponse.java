package com.example.own.club.dto;

import com.example.own.club.domain.AllianceRequestStatus;

/** 연합 요청의 수락·거절 응답 (contracts/api/09-club.md). allianceId는 거절이면 null이다. */
public record AllianceDecisionResponse(long requestId, AllianceRequestStatus status, Long allianceId) {
}
