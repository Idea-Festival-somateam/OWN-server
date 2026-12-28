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
                                 List<Participant> participants, Qr qr) {

    /**
     * QR 출석에서 지금 내가 할 수 있는 일
     *
     * @param opened        방장이 QR을 만들었는지
     * @param hostAbsent    방장이 오지 않은 것으로 처리됐는지
     * @param reported      내가 "방장이 안 왔어요"를 눌렀는지
     * @param reportsNeeded 방장 노쇼가 되는 데 필요한 인원
     * @param myStatus      내 출석. 아직 없으면 null
     * @param opensAt       방장이 QR을 만들 수 있게 되는 시간
     * @param reportableAt  방장이 안 왔다고 알릴 수 있게 되는 시간
     * @param hasLocation   모임 좌표가 있어 300m 판정을 하는지
     */
    public record Qr(boolean opened, boolean hostAbsent, boolean canOpen, boolean canCheckIn,
                     boolean canReportHostAbsent, boolean reported, int reportCount, int reportsNeeded,
                     AttendanceStatus myStatus, OffsetDateTime opensAt, OffsetDateTime reportableAt,
                     boolean hasLocation) {
    }

    public record Deputy(long userId, String nickname, String profileImageUrl) {
    }

    /**
     * @param status          아직 출석이 없으면 null
     * @param deputyCandidate 대리인으로 정할 수 있는 사람인지. canSetDeputy가 false면 null
     */
    public record Participant(long userId, String nickname, String profileImageUrl, boolean isAuthor,
                              AttendanceStatus status, Boolean deputyCandidate) {
    }
}
