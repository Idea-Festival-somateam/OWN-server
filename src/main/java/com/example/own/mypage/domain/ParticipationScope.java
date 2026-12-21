package com.example.own.mypage.domain;

/** 내 참가 모임 범위 (contracts/api/05-mypage-notification.md의 scope). */
public enum ParticipationScope {
    /** 확정 상태이고 종료 전인 모임 (모집 취소된 모임은 뺀다) */
    UPCOMING,
    /** 확정 상태로 끝난 모임 */
    PAST,
    /** 내가 취소했거나 모집이 취소된 모임 */
    CANCELLED
}
