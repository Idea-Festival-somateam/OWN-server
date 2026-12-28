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
 * 모임 하나의 출석 기록 상태와 대리인 (PRD v2 BR-54~56). 대리인을 정하거나, 출석 기록을 요청하거나, 출석을 처음 저장할 때 만든다.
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

    /** 출석 기록 요청 알림을 보낸 시간. 서버를 다시 켜도 두 번 보내지 않게 남긴다 (BR-108) */
    @Column(name = "requested_at")
    private Instant requestedAt;

    /** 기한이 가까워 한 번 더 보낸 시간 */
    @Column(name = "reminded_at")
    private Instant remindedAt;

    /** MVP 알림을 처리한 시간. 뽑힌 사람이 없어도 남긴다 */
    @Column(name = "mvp_notified_at")
    private Instant mvpNotifiedAt;

    /** 방장이 만든 QR에 담는 값. 아직 만들지 않았으면 null */
    @Column(name = "qr_token", length = 40)
    private String qrToken;

    /** 방장이 QR을 처음 만든 시간 */
    @Column(name = "qr_opened_at")
    private Instant qrOpenedAt;

    /** 참가자 절반 이상이 방장이 안 왔다고 알려 처리한 시간 */
    @Column(name = "host_absent_at")
    private Instant hostAbsentAt;

    protected AttendanceSheet() {
    }

    public AttendanceSheet(long postId) {
        this.postId = postId;
    }

    /** 처음이면 QR 값을 정하고, 다시 만들면 같은 값을 준다 */
    public String openQr(String token, Instant now) {
        if (qrToken == null) {
            qrToken = token;
            qrOpenedAt = now.truncatedTo(ChronoUnit.MICROS);
        }
        return qrToken;
    }

    public boolean isQrOpened() {
        return qrOpenedAt != null;
    }

    public boolean matchesQr(String token) {
        return qrToken != null && qrToken.equals(token);
    }

    public void markHostAbsent(Instant now) {
        hostAbsentAt = now.truncatedTo(ChronoUnit.MICROS);
    }

    public boolean isHostAbsent() {
        return hostAbsentAt != null;
    }

    /** 일정이나 장소가 바뀌었다. 대리인은 그대로 둔다 */
    public void resetQr() {
        qrToken = null;
        qrOpenedAt = null;
        hostAbsentAt = null;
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

    /**
     * 출석 기록 요청을 보낸 것으로 남긴다.
     *
     * @param again 기한이 가까워 한 번 더 보내는 때인지. 첫 요청을 놓쳤으면 이때 하나만 보낸다
     * @return 이번에 보내야 하면 true
     */
    public boolean markRequested(boolean again, Instant now) {
        if (isRecorded() || remindedAt != null || (!again && requestedAt != null)) {
            return false;
        }
        if (requestedAt == null) {
            requestedAt = now;
        }
        if (again) {
            remindedAt = now;
        }
        return true;
    }

    /** @return 처음이면 true */
    public boolean markMvpNotified(Instant now) {
        if (mvpNotifiedAt != null) {
            return false;
        }
        mvpNotifiedAt = now;
        return true;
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
