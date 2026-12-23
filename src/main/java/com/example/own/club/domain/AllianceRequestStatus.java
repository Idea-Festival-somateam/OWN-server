package com.example.own.club.domain;

/** 연합 요청 상태 (contracts/api/00-common.md 공통 값, PRD v2 BR-50). */
public enum AllianceRequestStatus {
    /** 대기 */
    PENDING,
    /** 수락 */
    ACCEPTED,
    /** 거절 */
    REJECTED,
    /** 만료 */
    EXPIRED
}
