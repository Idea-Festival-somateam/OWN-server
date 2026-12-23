package com.example.own.attendance.dto;

import com.example.own.attendance.domain.AttendancePolicy;

/**
 * 한 사람의 출석률 (contracts/api/00-common.md의 '경기 기록' attendance, PRD v2 BR-65, BR-66, BR-68).
 * 기록이 모자라면 recordCount만 있고 나머지는 null이다. 앱은 '기록 모으는 중'으로 보여준다.
 *
 * @param recordCount   센 기록 수. 연락 후 불참은 세지 않는다
 * @param attendedCount 출석과 지각을 합친 수
 * @param lateCount     그중 지각한 수
 * @param rate          출석률(%). 소수점 아래를 버린다. 참가 조건도 이 값으로 본다
 */
public record AttendanceSummary(int recordCount, Integer attendedCount, Integer lateCount, Integer rate) {

    public static final AttendanceSummary NONE = new AttendanceSummary(0, null, null, null);

    /** @param attendedCount 지각을 포함한다 */
    public static AttendanceSummary of(int recordCount, int attendedCount, int lateCount) {
        if (recordCount < AttendancePolicy.RATE_MIN_RECORDS) {
            return new AttendanceSummary(recordCount, null, null, null);
        }
        return new AttendanceSummary(recordCount, attendedCount, lateCount, attendedCount * 100 / recordCount);
    }
}
