package com.example.own.moderation.domain;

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
import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * 타임아웃 해제 요청 (PRD v2 BR-82, BR-83). 타임아웃 하나에 클럽마다 하나뿐이다.
 *
 * <p>클럽을 떠나거나 새 타임아웃을 받으면 EXPIRED로 바꿔 저장한다. 타임아웃이 끝난 것은 저장하지 않고 {@link #statusAt}이
 * 서버 시간으로 판단한다.
 */
@Entity
@Table(name = "timeout_release_requests",
        uniqueConstraints = @UniqueConstraint(name = "uk_timeout_release_requests_strike_club",
                columnNames = {"strike_id", "club_id"}),
        indexes = {
                @Index(name = "idx_timeout_release_requests_club", columnList = "club_id, status"),
                @Index(name = "idx_timeout_release_requests_user", columnList = "user_id, status")
        })
public class TimeoutReleaseRequest {

    public static final int MESSAGE_MAX = 200;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 풀어 달라는 타임아웃 (ModerationStrike) */
    @Column(name = "strike_id", nullable = false, updatable = false)
    private Long strikeId;

    @Column(name = "club_id", nullable = false, updatable = false)
    private Long clubId;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Column(nullable = false, updatable = false, length = MESSAGE_MAX)
    private String message;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ReleaseRequestStatus status;

    /** 그 타임아웃이 끝나는 시각 */
    @Column(name = "timeout_until", nullable = false, updatable = false)
    private Instant timeoutUntil;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected TimeoutReleaseRequest() {
    }

    public TimeoutReleaseRequest(ModerationStrike timeout, long clubId, String message, Instant now) {
        this.strikeId = timeout.getId();
        this.userId = timeout.getUserId();
        this.timeoutUntil = timeout.getTimeoutUntil();
        this.clubId = clubId;
        this.message = message;
        this.status = ReleaseRequestStatus.PENDING;
        this.createdAt = now.truncatedTo(ChronoUnit.MICROS);
    }

    /** 처리되지 않은 채 타임아웃이 끝났으면 EXPIRED다. */
    public ReleaseRequestStatus statusAt(Instant now) {
        return status == ReleaseRequestStatus.PENDING && !now.isBefore(timeoutUntil)
                ? ReleaseRequestStatus.EXPIRED : status;
    }

    /** @param decision RELEASED(풀기) 또는 KEPT(그대로). 부르는 쪽이 statusAt으로 대기 중인지 먼저 확인한다 */
    public void decide(ReleaseRequestStatus decision) {
        if (status != ReleaseRequestStatus.PENDING) {
            throw new IllegalStateException("이미 처리된 해제 요청이다: requestId=" + id + ", status=" + status);
        }
        status = decision;
    }

    public Long getId() {
        return id;
    }

    public Long getStrikeId() {
        return strikeId;
    }

    public Long getClubId() {
        return clubId;
    }

    public Long getUserId() {
        return userId;
    }

    public String getMessage() {
        return message;
    }

    public ReleaseRequestStatus getStatus() {
        return status;
    }

    public Instant getTimeoutUntil() {
        return timeoutUntil;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
