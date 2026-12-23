package com.example.own.club.domain;

/** 클럽 가입 방식 (contracts/api/00-common.md 공통 값, PRD v2 BR-36). */
public enum ClubJoinType {
    /** 바로 가입 */
    INSTANT,
    /** 승인 후 가입 */
    APPROVAL
}
