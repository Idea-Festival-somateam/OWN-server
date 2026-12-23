package com.example.own.club.dto;

import com.example.own.club.domain.ClubJoinRequestStatus;

/** 가입 거절 응답 (contracts/api/09-club.md) */
public record ClubJoinRejectResponse(long requestId, ClubJoinRequestStatus status) {
}
