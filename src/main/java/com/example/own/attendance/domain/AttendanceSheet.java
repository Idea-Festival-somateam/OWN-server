package com.example.own.attendance.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/**
 * 모임 하나의 출석 기록 상태와 대리인 (PRD v2 BR-54~56). 대리인을 정하거나 출석을 처음 저장할 때 만든다.
 * 모집글 행을 잠근 뒤에만 만들고 바꾼다.
 */
@Entity
@Table(name = "attendance_sheets",
        uniqueConstraints = @UniqueConstraint(name = "uk_attendance_sheets_post", columnNames = "post_id"))
public class AttendanceSheet {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "post_id", nullable = false, updatable = false)
    private Long postId;

    /** 처음 저장한 시간. 평가 기한을 여기서부터 센다. 아직이면 null */
    @Column(name = "recorded_at")
    private Instant recordedAt;

    /** 기한이 지나 전원 출석으로 처리됐는지 (BR-56) */
    @Column(name = "auto_recorded", nullable = false)
    private boolean autoRecorded;

    @Column(name = "deputy_user_id")
    private Long deputyUserId;

    /**
     * 지정할 때의 클럽 멤버 줄과 참가 줄. 나가거나 취소하면 그 줄이 없어지고, 다시 들어와도 새 줄이라
     * 한 번 없어진 대리인이 저절로 돌아오지 않는다.
     */
    @Column(name = "deputy_member_id")
    private Long deputyMemberId;

    /** 대리인이 작성자면 참가 줄이 없어서 null */
    @Column(name = "deputy_participation_id")
    private Long deputyParticipationId;

    protected AttendanceSheet() {
    }

    public AttendanceSheet(long postId) {
        this.postId = postId;
    }

    public boolean isRecorded() {
        return recordedAt != null;
    }

    /** 담당이 저장했다. 고칠 때는 처음 시간을 그대로 둬서 평가 기한이 바뀌지 않는다. */
    public void record(Instant now) {
        if (recordedAt == null) {
            recordedAt = now.truncatedTo(ChronoUnit.MICROS);
        }
    }

    /** 기한이 지나 전원 출석으로 처리한다. 작업이 늦게 돌아도 처리된 시간은 기한 시각이다. */
    public void recordAutomatically(Instant deadline) {
        if (recordedAt != null) {
            throw new IllegalStateException("이미 기록한 출석은 자동으로 처리할 수 없다: postId=" + postId);
        }
        recordedAt = deadline;
        autoRecorded = true;
    }

    public void assignDeputy(long userId, long memberId, Long participationId) {
        deputyUserId = userId;
        deputyMemberId = memberId;
        deputyParticipationId = participationId;
    }

    public void clearDeputy() {
        deputyUserId = null;
        deputyMemberId = null;
        deputyParticipationId = null;
    }

    /** 지정할 때의 멤버십과 참가가 그대로 이어지고 있는가 */
    public boolean deputyMatches(Long memberId, Long participationId) {
        return memberId != null && memberId.equals(deputyMemberId)
                && Objects.equals(participationId, deputyParticipationId);
    }

    public Instant getRecordedAt() {
        return recordedAt;
    }

    public boolean isAutoRecorded() {
        return autoRecorded;
    }

    public Long getDeputyUserId() {
        return deputyUserId;
    }
}
