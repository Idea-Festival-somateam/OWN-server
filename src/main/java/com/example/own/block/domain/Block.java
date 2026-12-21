package com.example.own.block.domain;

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
 * 차단: blocker가 blocked를 차단했다 (PRD BR-25, FR-SAFE-02). 방향이 있어서 서로 차단하면 두 줄이다.
 * 같은 차단은 유니크 제약으로 한 번만 저장된다.
 */
@Entity
@Table(name = "blocks",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_blocks_blocker_blocked", columnNames = {"blocker_id", "blocked_id"}),
        // 차단 목록은 blocker의 차단을 최근 순(id 역순)으로 읽는다
        indexes = @Index(name = "idx_blocks_blocker_id_id", columnList = "blocker_id, id"))
public class Block {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "blocker_id", nullable = false, updatable = false)
    private User blocker;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "blocked_id", nullable = false, updatable = false)
    private User blocked;

    @Column(name = "blocked_at", nullable = false, updatable = false)
    private Instant blockedAt;

    protected Block() {
    }

    public Block(User blocker, User blocked, Instant blockedAt) {
        this.blocker = blocker;
        this.blocked = blocked;
        this.blockedAt = blockedAt;
    }

    public Long getId() {
        return id;
    }

    public User getBlocked() {
        return blocked;
    }

    public Instant getBlockedAt() {
        return blockedAt;
    }
}
