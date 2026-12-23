package com.example.own.attendance.dto;

import com.example.own.attendance.domain.AttendanceStatus;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 출석 보기 (contracts/api/10-game-record.md)
 *
 * @param recordedAt   처음 저장한 시간. 아직 기록하지 않았으면 null
 * @param canRecord    내가 지금 출석을 기록하거나 고칠 수 있는지
 * @param canSetDeputy 내가 지금 대리인을 정할 수 있는지
 * @param deputy       없으면 null
 */
public record AttendanceResponse(long postId, OffsetDateTime recordDeadlineAt, OffsetDateTime recordedAt,
                                 boolean autoRecorded, boolean canRecord, boolean canSetDeputy, Deputy deputy,
                                 List<Participant> participants) {

    public record Deputy(long userId, String nickname, String profileImageUrl) {
    }

    /**
     * @param status          아직 기록하지 않았으면 null
     * @param deputyCandidate 대리인으로 정할 수 있는 사람인지. canSetDeputy가 false면 null
     */
    public record Participant(long userId, String nickname, String profileImageUrl, boolean isAuthor,
                              AttendanceStatus status, Boolean deputyCandidate) {
    }
}
