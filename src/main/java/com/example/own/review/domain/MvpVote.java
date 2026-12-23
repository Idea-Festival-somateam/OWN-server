package com.example.own.review.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/** MVP 투표. 한 경기에 한 사람이 한 표다 (PRD v2 BR-61). */
@Entity
@Table(name = "mvp_votes",
        uniqueConstraints = @UniqueConstraint(name = "uk_mvp_votes_post_voter", columnNames = {"post_id", "voter_id"}),
        indexes = @Index(name = "idx_mvp_votes_target", columnList = "target_id"))
public class MvpVote {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "post_id", nullable = false, updatable = false)
    private Long postId;

    @Column(name = "voter_id", nullable = false, updatable = false)
    private Long voterId;

    @Column(name = "target_id", nullable = false)
    private Long targetId;

    protected MvpVote() {
    }

    public MvpVote(long postId, long voterId, long targetId) {
        this.postId = postId;
        this.voterId = voterId;
        this.targetId = targetId;
    }

    public void changeTarget(long targetId) {
        this.targetId = targetId;
    }

    public Long getPostId() {
        return postId;
    }

    public Long getVoterId() {
        return voterId;
    }

    public Long getTargetId() {
        return targetId;
    }
}
