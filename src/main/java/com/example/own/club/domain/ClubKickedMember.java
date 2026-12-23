package com.example.own.club.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

/** 강퇴 목록 (PRD v2 BR-46). 여기 있는 사람은 풀어 줄 때까지 그 클럽에 다시 가입하거나 신청할 수 없다. */
@Entity
@Table(name = "club_kicked_members",
        uniqueConstraints = @UniqueConstraint(name = "uk_club_kicked_members_club_user",
                columnNames = {"club_id", "user_id"}),
        // 맞춤 추천이 사용자로 찾는다
        indexes = @Index(name = "idx_club_kicked_members_user", columnList = "user_id"))
public class ClubKickedMember {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "club_id", nullable = false, updatable = false)
    private Long clubId;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Column(name = "kicked_at", nullable = false, updatable = false)
    private Instant kickedAt;

    protected ClubKickedMember() {
    }

    public ClubKickedMember(long clubId, long userId, Instant now) {
        this.clubId = clubId;
        this.userId = userId;
        this.kickedAt = now.truncatedTo(ChronoUnit.MICROS);
    }

    public Long getUserId() {
        return userId;
    }

    public Instant getKickedAt() {
        return kickedAt;
    }
}
