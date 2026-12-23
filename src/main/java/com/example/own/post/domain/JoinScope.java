package com.example.own.post.domain;

/** 클럽 모집글에 참가할 수 있는 사람 (PRD v2 BR-30). 개인 모집글에는 없다. */
public enum JoinScope {
    /** 그 클럽 멤버만. 목록에는 누구에게나 보인다 */
    MEMBERS_ONLY,
    ANYONE
}
