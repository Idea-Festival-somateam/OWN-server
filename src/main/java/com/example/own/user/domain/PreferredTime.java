package com.example.own.user.domain;

/**
 * 선호 시간 조합 8가지: 평일(월~금)·주말(토·일) × 시간대 (contracts/api/00-common.md 공통 값, PRD BR-19a).
 * 시간대 구간은 TimeSlot과 같다: MORNING 6~12시, AFTERNOON 12~18시, EVENING 18~22시, NIGHT 22~6시.
 */
public enum PreferredTime {
    WEEKDAY_MORNING, WEEKDAY_AFTERNOON, WEEKDAY_EVENING, WEEKDAY_NIGHT,
    WEEKEND_MORNING, WEEKEND_AFTERNOON, WEEKEND_EVENING, WEEKEND_NIGHT
}
