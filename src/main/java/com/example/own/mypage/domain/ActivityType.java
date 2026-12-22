package com.example.own.mypage.domain;

/** 활동 내역의 종류 (contracts/api/05-mypage-notification.md의 GET /v1/me/activities). */
public enum ActivityType {
    /** 내가 모집글을 썼다 */
    POST_CREATED,
    /** 내가 모집을 취소했다 (참가자가 있던 글) */
    POST_CANCELLED,
    /** 내가 참가했다 */
    JOINED,
    /** 내가 참가를 취소했다 */
    PARTICIPATION_CANCELLED,
    /** 내가 쓰거나 참가한 모임이 끝났다 */
    ENDED
}
