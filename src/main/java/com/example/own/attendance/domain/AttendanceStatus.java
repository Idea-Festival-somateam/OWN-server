package com.example.own.attendance.domain;

/** 출석 상태 (PRD v2 BR-57) */
public enum AttendanceStatus {
    /** 출석 */
    PRESENT,
    /** 지각 */
    LATE,
    /** 연락 후 불참 */
    EXCUSED,
    /** 노쇼 */
    NO_SHOW
}
