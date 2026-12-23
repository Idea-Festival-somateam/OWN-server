package com.example.own.attendance.domain;

import java.time.Duration;
import java.time.Instant;

/** 출석 기록과 평가의 기한 (PRD v2 BR-55, BR-56, BR-59, BR-62). 모두 서버 시간으로 판단하고, 기한이 된 시각부터는 지난 것이다. */
public final class AttendancePolicy {

    /** 모임이 끝난 뒤 출석을 기록하고 고칠 수 있는 시간 */
    public static final Duration RECORD_PERIOD = Duration.ofHours(48);

    /** 출석이 처음 기록된 뒤 평가할 수 있는 시간 */
    public static final Duration REVIEW_PERIOD = Duration.ofHours(48);

    private AttendancePolicy() {
    }

    public static Instant recordDeadline(Instant endAt) {
        return endAt.plus(RECORD_PERIOD);
    }
}
