package com.example.own.participation.domain;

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

/**
 * 참가 기록 (PRD 6.4, BR-09~12). 한 사람이 한 모임에 '확정' 참가를 둘 이상 가질 수 없고,
 * 취소 기록과 확정 기록은 함께 있을 수 있다 (취소 뒤 재신청, BR-12).
 *
 * <p>중복 확정은 DB 유니크 제약으로도 막는다 (PRD 13장). MySQL은 조건부 유니크를 지원하지 않아서,
 * 확정일 때만 사용자 ID를 담는 {@code confirmedUserId}에 (post_id, confirmed_user_id) 유니크를 건다.
 * 취소되면 이 값이 null이 되어 유니크에서 빠지고(NULL은 서로 다른 값), 같은 사람의 취소 기록은 여러 개 남을 수 있다.
 */
@Entity
@Table(name = "participations",
        uniqueConstraints = @UniqueConstraint(name = Participation.UNIQUE_CONFIRMED,
                columnNames = {"post_id", "confirmed_user_id"}),
        indexes = @Index(name = "idx_participations_post_user", columnList = "post_id, user_id"))
public class Participation {

    public static final String UNIQUE_CONFIRMED = "uk_participations_post_confirmed_user";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "post_id", nullable = false, updatable = false)
    private Long postId;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ParticipationStatus status;

    /** 확정일 때만 userId와 같은 값이고, 취소되면 null이다. 중복 확정을 막는 유니크 제약용이다. */
    @Column(name = "confirmed_user_id")
    private Long confirmedUserId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    protected Participation() {
    }

    /** 새로 확정된 참가. 모집글 검증은 호출하는 쪽이 끝낸다. */
    public static Participation confirm(long postId, long userId, Instant now) {
        Participation participation = new Participation();
        participation.postId = postId;
        participation.userId = userId;
        participation.status = ParticipationStatus.CONFIRMED;
        participation.confirmedUserId = userId;
        participation.createdAt = now;
        return participation;
    }

    /** 확정 참가를 취소한다. 이미 취소된 참가에는 아무것도 하지 않는다. */
    public void cancel(Instant now) {
        if (status == ParticipationStatus.CANCELLED) {
            return;
        }
        status = ParticipationStatus.CANCELLED;
        confirmedUserId = null;
        cancelledAt = now;
    }

    public Long getId() {
        return id;
    }

    public Long getPostId() {
        return postId;
    }

    public Long getUserId() {
        return userId;
    }

    public ParticipationStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getCancelledAt() {
        return cancelledAt;
    }
}
