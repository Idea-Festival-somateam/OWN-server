package com.example.own.attendance.dto;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** 출석률 계산과 표시 시작 (PRD v2 BR-65, BR-68). */
class AttendanceSummaryTest {

    @Test
    void 기록이_5번부터_보인다() {
        assertThat(AttendanceSummary.of(4, 4, 1)).isEqualTo(new AttendanceSummary(4, null, null, null));
        assertThat(AttendanceSummary.of(5, 4, 1)).isEqualTo(new AttendanceSummary(5, 4, 1, 80));
    }

    @Test
    void 소수점_아래는_버린다() {
        assertThat(AttendanceSummary.of(6, 5, 0).rate()).isEqualTo(83);
        assertThat(AttendanceSummary.of(19, 17, 0).rate()).isEqualTo(89);
    }

    @Test
    void 모두_노쇼면_0이고_모두_나왔으면_100이다() {
        assertThat(AttendanceSummary.of(5, 0, 0).rate()).isZero();
        assertThat(AttendanceSummary.of(20, 20, 20).rate()).isEqualTo(100);
    }
}
