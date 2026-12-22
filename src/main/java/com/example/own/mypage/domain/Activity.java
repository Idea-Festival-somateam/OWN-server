package com.example.own.mypage.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * 활동 내역 한 건 (PRD FR-MY-03). 모집·참가·취소·종료가 일어난 같은 트랜잭션에서 쌓는다.
 * 삭제된 모집글의 내역은 남기지 않는다. 글을 지울 때 그 글의 내역도 함께 지운다.
 * 최신순은 id 역순이다 (id가 커서다).
 */
@Entity
@Table(name = "activities", indexes = {
        @Index(name = "idx_activities_user_id_id", columnList = "user_id, id"),
        @Index(name = "idx_activities_post_id", columnList = "post_id")
})
public class Activity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 30)
    private ActivityType type;

    @Column(name = "post_id", nullable = false, updatable = false)
    private Long postId;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;

    protected Activity() {
    }

    public Activity(long userId, ActivityType type, long postId, Instant occurredAt) {
        this.userId = userId;
        this.type = type;
        this.postId = postId;
        this.occurredAt = occurredAt;
    }

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public ActivityType getType() {
        return type;
    }

    public Long getPostId() {
        return postId;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }
}
