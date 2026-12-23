package com.example.own.club.domain;

/** 클럽 가입 신청 상태 (contracts/api/00-common.md 공통 값, PRD v2 BR-38). */
public enum ClubJoinRequestStatus {
    /** 대기 */
    PENDING,
    /** 승인 */
    APPROVED,
    /** 거절 */
    REJECTED,
    /** 만료 */
    EXPIRED,
    /** 신청한 사람이 취소 */
    CANCELLED
}
