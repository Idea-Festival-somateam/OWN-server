package com.example.own.grade.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** OWN 등급에 이미 반영한 경기. 반영하는 쪽이 모집글 행을 잠그고 이 줄이 있는지 먼저 봐서 두 번 반영되지 않는다. */
@Entity
@Table(name = "own_level_games")
public class AppliedGame {

    @Id
    @Column(name = "post_id")
    private Long postId;

    @Column(name = "applied_at", nullable = false, updatable = false)
    private Instant appliedAt;

    protected AppliedGame() {
    }

    public AppliedGame(long postId, Instant appliedAt) {
        this.postId = postId;
        this.appliedAt = appliedAt;
    }
}
