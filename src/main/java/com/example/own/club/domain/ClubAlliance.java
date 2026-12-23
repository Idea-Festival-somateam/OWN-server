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

/**
 * 지금 맺어져 있는 두 클럽의 연합 (PRD v2 BR-50~53). 풀면 줄을 지우고, 다시 맺으면 새 번호가 된다.
 *
 * <p>두 클럽 중 번호가 작은 쪽을 clubAId에 담아서, 같은 두 클럽의 연합은 하나만 생긴다.
 * 맺기와 풀기는 두 클럽 행을 번호가 작은 것부터 잠그고 한다.
 */
@Entity
@Table(name = "club_alliances",
        indexes = @Index(name = "idx_club_alliances_club_b", columnList = "club_b_id"),
        uniqueConstraints = @UniqueConstraint(name = "uk_club_alliances_clubs",
                columnNames = {"club_a_id", "club_b_id"}))
public class ClubAlliance {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 두 클럽 중 번호가 작은 클럽 */
    @Column(name = "club_a_id", nullable = false, updatable = false)
    private Long clubAId;

    /** 두 클럽 중 번호가 큰 클럽 */
    @Column(name = "club_b_id", nullable = false, updatable = false)
    private Long clubBId;

    @Column(name = "allied_at", nullable = false, updatable = false)
    private Instant alliedAt;

    protected ClubAlliance() {
    }

    public static ClubAlliance between(long clubId, long otherClubId, Instant now) {
        ClubAlliance alliance = new ClubAlliance();
        alliance.clubAId = Math.min(clubId, otherClubId);
        alliance.clubBId = Math.max(clubId, otherClubId);
        alliance.alliedAt = now.truncatedTo(ChronoUnit.MICROS);
        return alliance;
    }

    /** @param clubId 이 연합의 두 클럽 중 하나 */
    public long partnerOf(long clubId) {
        return clubAId == clubId ? clubBId : clubAId;
    }

    public Long getId() {
        return id;
    }

    public Long getClubAId() {
        return clubAId;
    }

    public Long getClubBId() {
        return clubBId;
    }

    public Instant getAlliedAt() {
        return alliedAt;
    }
}
