package com.example.own.attendance.service;

import com.example.own.attendance.domain.AttendancePolicy;
import com.example.own.attendance.dto.AttendanceSummary;
import com.example.own.attendance.repository.AttendanceRepository;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * 출석률 (PRD v2 BR-65~68). 프로필, 참가자 목록, 참가 조건이 같은 값을 쓴다.
 * 저장해 두지 않고 볼 때마다 출석 기록에서 계산해서, 출석을 고치면 바로 바뀐다.
 */
@Component
public class AttendanceRates {

    private final AttendanceRepository attendances;

    AttendanceRates(AttendanceRepository attendances) {
        this.attendances = attendances;
    }

    public AttendanceSummary of(long userId) {
        return of(List.of(userId)).getOrDefault(userId, AttendanceSummary.NONE);
    }

    /** @return 기록이 하나도 없는 사람은 들어 있지 않다 */
    public Map<Long, AttendanceSummary> of(Collection<Long> userIds) {
        return attendances.countRecent(userIds, AttendancePolicy.RATE_RECENT_RECORDS).stream()
                .collect(Collectors.toMap(AttendanceRepository.RecentCount::userId,
                        count -> AttendanceSummary.of((int) count.records(), (int) count.attended(),
                                (int) count.late())));
    }
}
