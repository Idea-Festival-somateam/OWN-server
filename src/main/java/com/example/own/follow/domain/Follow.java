package com.example.own.follow.domain;

import com.example.own.user.domain.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;

/**
 * 팔로우: follower가 followee를 팔로우한다 (PRD BR-27, FR-PROF-06). 승인 없이 바로 된다.
 * 같은 팔로우는 유니크 제약으로 한 번만 저장된다.
 */
@Entity
@Table(name = "follows",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_follows_follower_followee", columnNames = {"follower_id", "followee_id"}),
        // 팔로워 수와 팔로워 목록(최근 순)은 followee 쪽, 팔로잉 목록(최근 순)은 follower 쪽 인덱스로 읽는다.
        // 유니크 제약의 인덱스 (follower_id, followee_id)는 id 순 정렬을 받쳐 주지 못한다
        indexes = {
                @Index(name = "idx_follows_followee_id_id", columnList = "followee_id, id"),
                @Index(name = "idx_follows_follower_id_id", columnList = "follower_id, id")
        })
public class Follow {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "follower_id", nullable = false, updatable = false)
    private User follower;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "followee_id", nullable = false, updatable = false)
    private User followee;

    @Column(name = "followed_at", nullable = false, updatable = false)
    private Instant followedAt;

    protected Follow() {
    }

    public Follow(User follower, User followee, Instant followedAt) {
        this.follower = follower;
        this.followee = followee;
        this.followedAt = followedAt;
    }

    public Long getId() {
        return id;
    }

    /** 팔로우한 사람. 지연 로딩이라 트랜잭션 안에서 읽거나 join fetch로 가져온다 */
    public User getFollower() {
        return follower;
    }

    /** 팔로우된 사람. 지연 로딩이라 트랜잭션 안에서 읽거나 join fetch로 가져온다 */
    public User getFollowee() {
        return followee;
    }

    public Instant getFollowedAt() {
        return followedAt;
    }
}
