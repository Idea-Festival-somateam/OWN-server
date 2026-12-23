package com.example.own.moderation.domain;

/** 해제 요청의 상태 (PRD v2 BR-83, contracts/api/00-common.md) */
public enum ReleaseRequestStatus {
    PENDING,
    /** 풀기 */
    RELEASED,
    /** 그대로 */
    KEPT,
    /** 처리되기 전에 타임아웃이 끝났거나 클럽을 떠났다 */
    EXPIRED
}
