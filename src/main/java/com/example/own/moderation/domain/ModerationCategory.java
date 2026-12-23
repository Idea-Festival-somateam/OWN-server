package com.example.own.moderation.domain;

/** 걸리는 항목 (PRD v2 BR-75, contracts/api/00-common.md) */
public enum ModerationCategory {
    /** 욕설·모욕 */
    INSULT,
    /** 비하 */
    HATE,
    /** 성적인 내용 */
    SEXUAL,
    /** 개인정보·사적 접근 */
    PERSONAL_INFO
}
