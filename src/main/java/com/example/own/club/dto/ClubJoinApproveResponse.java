package com.example.own.club.dto;

import com.example.own.club.domain.ClubJoinRequestStatus;

/** 가입 승인 응답 (contracts/api/09-club.md). memberCount는 승인한 뒤의 인원이다. */
public record ClubJoinApproveResponse(long requestId, ClubJoinRequestStatus status, int memberCount) {
}
