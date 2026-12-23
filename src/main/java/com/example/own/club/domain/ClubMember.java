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
import java.time.Instant;

/** 지금 클럽에 있는 사람과 그 역할 (PRD v2 BR-40). 한 사람은 한 클럽에 한 줄만 있다. */
@Entity
@Table(name = "club_members",
        // 내 클럽 목록이 사용자로 찾는다
        indexes = @Index(name = "idx_club_members_user", columnList = "user_id"),
        uniqueConstraints = @UniqueConstraint(name = ClubMember.UNIQUE_CLUB_USER,
        columnNames = {"club_id", "user_id"}))
public class ClubMember {

    public static final String UNIQUE_CLUB_USER = "uk_club_members_club_user";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "club_id", nullable = false, updatable = false)
    private Long clubId;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ClubRole role;

    @Column(name = "joined_at", nullable = false, updatable = false)
    private Instant joinedAt;

    protected ClubMember() {
    }

    /** 클럽을 만든 사람이 클럽장이 된다 (BR-35). */
    public static ClubMember leader(long clubId, long userId, Instant now) {
        return create(clubId, userId, ClubRole.LEADER, now);
    }

    /** 가입한 사람은 일반 멤버로 시작한다. */
    public static ClubMember member(long clubId, long userId, Instant now) {
        return create(clubId, userId, ClubRole.MEMBER, now);
    }

    private static ClubMember create(long clubId, long userId, ClubRole role, Instant now) {
        ClubMember member = new ClubMember();
        member.clubId = clubId;
        member.userId = userId;
        member.role = role;
        member.joinedAt = now;
        return member;
    }

    /** 운영진 지정·해제와 클럽장 넘기기. 클럽 행을 잠근 뒤에 부른다. */
    public void changeRole(ClubRole role) {
        this.role = role;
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

    public ClubRole getRole() {
        return role;
    }

    public Instant getJoinedAt() {
        return joinedAt;
    }
}
