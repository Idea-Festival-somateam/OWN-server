package com.example.own.club.domain;

/** 클럽 역할 (contracts/api/00-common.md 공통 값, PRD v2 BR-40). 클럽마다 LEADER는 한 명이다. */
public enum ClubRole {
    /** 클럽장 */
    LEADER,
    /** 운영진 */
    STAFF,
    /** 멤버 */
    MEMBER;

    /** 클럽 정보 수정처럼 클럽장과 운영진이 하는 일을 할 수 있는지 (BR-43) */
    public boolean isStaffOrLeader() {
        return this == LEADER || this == STAFF;
    }
}
