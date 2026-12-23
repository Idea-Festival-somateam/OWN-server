package com.example.own.club.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * '승인 후 가입' 클럽의 가입 신청 (PRD v2 BR-36, BR-38). 처리된 신청은 기록으로 남고, 다시 신청하면 새 줄이 생긴다.
 *
 * <p>대기 중인 신청은 한 사람이 클럽마다 하나뿐이다. 참가 기록(Participation)과 같은 방법으로, 대기 중일 때만 사용자 ID를 담는
 * {@code pendingUserId}에 (club_id, pending_user_id) 유니크를 건다. 처리되면 null이 되어 유니크에서 빠진다.
 *
 * <p>상태를 바꾸는 일은 모두 클럽 행을 잠그고(ClubRepository.findByIdForUpdate) 한다. 그래서 승인과 취소가 겹쳐도 하나만 된다.
 */
@Entity
@Table(name = "club_join_requests",
        uniqueConstraints = @UniqueConstraint(name = ClubJoinRequest.UNIQUE_PENDING,
                columnNames = {"club_id", "pending_user_id"}),
        // 만료 작업이 기한이 지난 대기 신청을 찾는다
        indexes = {
                @Index(name = "idx_club_join_requests_status_expires", columnList = "status, expires_at"),
                // 내 클럽의 신청 중 목록이 사용자로 찾는다
                @Index(name = "idx_club_join_requests_pending_user", columnList = "pending_user_id")
        })
public class ClubJoinRequest {

    public static final String UNIQUE_PENDING = "uk_club_join_requests_club_pending_user";

    /** 처리되지 않은 신청이 만료되기까지의 시간 (BR-38) */
    public static final Duration VALID_FOR = Duration.ofDays(7);

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "club_id", nullable = false, updatable = false)
    private Long clubId;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ClubJoinRequestStatus status;

    /** 대기 중일 때만 userId와 같은 값이고, 처리되면 null이다. 중복 신청을 막는 유니크 제약용이다. */
    @Column(name = "pending_user_id")
    private Long pendingUserId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** 이 시각이 되면 만료된 것으로 본다 */
    @Column(name = "expires_at", nullable = false, updatable = false)
    private Instant expiresAt;

    protected ClubJoinRequest() {
    }

    public static ClubJoinRequest create(long clubId, long userId, Instant now) {
        ClubJoinRequest request = new ClubJoinRequest();
        request.clubId = clubId;
        request.userId = userId;
        request.status = ClubJoinRequestStatus.PENDING;
        request.pendingUserId = userId;
        // DB에 남는 자리까지만 써서, 처음 응답과 다시 읽은 응답의 시각이 같다
        request.createdAt = now.truncatedTo(ChronoUnit.MICROS);
        request.expiresAt = request.createdAt.plus(VALID_FOR);
        return request;
    }

    /** 아직 처리할 수 있는 신청인지. 만료 작업이 늦어도 서버 시간으로 판단한다. */
    public boolean isWaiting(Instant now) {
        return status == ClubJoinRequestStatus.PENDING && now.isBefore(expiresAt);
    }

    /** 만료 작업이 만료로 바꿔야 하는 신청인지 */
    public boolean isOverdue(Instant now) {
        return status == ClubJoinRequestStatus.PENDING && !now.isBefore(expiresAt);
    }

    public void approve() {
        finish(ClubJoinRequestStatus.APPROVED);
    }

    public void reject() {
        finish(ClubJoinRequestStatus.REJECTED);
    }

    public void expire() {
        finish(ClubJoinRequestStatus.EXPIRED);
    }

    /** 신청한 사람이 취소한다. */
    public void cancel() {
        finish(ClubJoinRequestStatus.CANCELLED);
    }

    private void finish(ClubJoinRequestStatus result) {
        if (status != ClubJoinRequestStatus.PENDING) {
            throw new IllegalStateException("이미 처리된 가입 신청이다: requestId=" + id + ", status=" + status);
        }
        status = result;
        pendingUserId = null;
    }

    public Long getId() {
        return id;
    }

    public Long getClubId() {
        return clubId;
    }

    public Long getUserId() {
        return userId;
    }

    public ClubJoinRequestStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }
}
