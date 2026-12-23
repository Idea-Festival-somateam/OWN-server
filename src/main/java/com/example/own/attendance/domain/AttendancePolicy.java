package com.example.own.attendance.domain;

import java.time.Duration;
import java.time.Instant;

/**
 * 출석 기록과 평가의 기한 (PRD v2 BR-55, BR-56, BR-59, BR-62)과 출석률을 세는 기준 (BR-66, BR-68).
 * 기한은 모두 서버 시간으로 판단하고, 기한이 된 시각부터는 지난 것이다.
 */
public final class AttendancePolicy {

    /** 모임이 끝난 뒤 출석을 기록하고 고칠 수 있는 시간 */
    public static final Duration RECORD_PERIOD = Duration.ofHours(48);

    /** 기한이 이만큼 남았는데 기록이 없으면 한 번 더 알린다 (BR-108) */
    public static final Duration REMIND_BEFORE_DEADLINE = Duration.ofHours(12);

    /** 출석이 처음 기록된 뒤 평가할 수 있는 시간 */
    public static final Duration REVIEW_PERIOD = Duration.ofHours(48);

    /** 출석률은 이만큼의 최근 기록으로 계산한다 */
    public static final int RATE_RECENT_RECORDS = 20;

    /** 기록이 이보다 적으면 출석률을 보여주지 않고, 참가 조건도 통과시킨다 */
    public static final int RATE_MIN_RECORDS = 5;

    private AttendancePolicy() {
    }

    public static Instant recordDeadline(Instant endAt) {
        return endAt.plus(RECORD_PERIOD);
    }
}
