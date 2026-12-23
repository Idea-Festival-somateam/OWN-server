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
 * 연합 요청 (PRD v2 BR-50). 처리된 요청은 기록으로 남고, 다시 요청하면 새 줄이 생긴다.
 *
 * <p>두 클럽 사이에 대기 중인 요청은 어느 쪽이 보냈든 하나다. 대기 중일 때만 두 클럽 번호를 담는 {@code pendingPair}에
 * 유니크를 건다. 처리되면 null이 되어 유니크에서 빠진다.
 *
 * <p>기한이 지난 요청을 바꾸는 작업은 따로 없다. 읽을 때마다 {@link #statusAt}으로 판단하고,
 * 다시 요청할 때 옛 요청을 EXPIRED로 바꾼다.
 */
@Entity
@Table(name = "club_alliance_requests",
        indexes = {
                @Index(name = "idx_club_alliance_requests_to", columnList = "to_club_id, status"),
                @Index(name = "idx_club_alliance_requests_from", columnList = "from_club_id")
        },
        uniqueConstraints = @UniqueConstraint(name = "uk_club_alliance_requests_pending_pair",
                columnNames = "pending_pair"))
public class ClubAllianceRequest {

    /** 처리되지 않은 요청이 만료되기까지의 시간 (BR-50) */
    public static final Duration VALID_FOR = Duration.ofDays(7);

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "from_club_id", nullable = false, updatable = false)
    private Long fromClubId;

    @Column(name = "to_club_id", nullable = false, updatable = false)
    private Long toClubId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AllianceRequestStatus status;

    /** 대기 중일 때만 "작은 번호:큰 번호"이고, 처리되면 null이다 */
    @Column(name = "pending_pair", length = 41)
    private String pendingPair;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** 이 시각이 되면 만료된 것으로 본다 */
    @Column(name = "expires_at", nullable = false, updatable = false)
    private Instant expiresAt;

    protected ClubAllianceRequest() {
    }

    public static ClubAllianceRequest create(long fromClubId, long toClubId, Instant now) {
        ClubAllianceRequest request = new ClubAllianceRequest();
        request.fromClubId = fromClubId;
        request.toClubId = toClubId;
        request.status = AllianceRequestStatus.PENDING;
        request.pendingPair = pairOf(fromClubId, toClubId);
        request.createdAt = now.truncatedTo(ChronoUnit.MICROS);
        request.expiresAt = request.createdAt.plus(VALID_FOR);
        return request;
    }

    /** 어느 쪽이 보냈든 같은 두 클럽이면 같은 값이다 */
    public static String pairOf(long clubId, long otherClubId) {
        return Math.min(clubId, otherClubId) + ":" + Math.max(clubId, otherClubId);
    }

    /** 서버 시간으로 본 지금 상태. 기한이 지난 대기 요청은 EXPIRED다 */
    public AllianceRequestStatus statusAt(Instant now) {
        return status == AllianceRequestStatus.PENDING && !now.isBefore(expiresAt)
                ? AllianceRequestStatus.EXPIRED : status;
    }

    public void accept() {
        finish(AllianceRequestStatus.ACCEPTED);
    }

    public void reject() {
        finish(AllianceRequestStatus.REJECTED);
    }

    public void expire() {
        finish(AllianceRequestStatus.EXPIRED);
    }

    private void finish(AllianceRequestStatus result) {
        if (status != AllianceRequestStatus.PENDING) {
            throw new IllegalStateException("이미 처리된 연합 요청이다: requestId=" + id + ", status=" + status);
        }
        status = result;
        pendingPair = null;
    }

    /** @param clubId 보낸 클럽이나 받은 클럽 */
    public long partnerOf(long clubId) {
        return fromClubId == clubId ? toClubId : fromClubId;
    }

    public Long getId() {
        return id;
    }

    public Long getFromClubId() {
        return fromClubId;
    }

    public Long getToClubId() {
        return toClubId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }
}
