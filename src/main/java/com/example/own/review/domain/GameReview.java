package com.example.own.review.domain;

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

/**
 * 한 경기에서 한 사람이 다른 사람에게 남긴 평가. 댓글도 여기에 있다 (한 경기에 한 사람에게 하나, PRD v2 BR-72).
 * 누가 썼는지는 어떤 응답에도 넣지 않는다 (BR-60). 불참으로 고친 사람의 평가는 지우지 않고 읽을 때 뺀다 (BR-59).
 */
@Entity
@Table(name = "game_reviews",
        uniqueConstraints = @UniqueConstraint(name = "uk_game_reviews_post_reviewer_target",
                columnNames = {"post_id", "reviewer_id", "target_id"}),
        indexes = @Index(name = "idx_game_reviews_target", columnList = "target_id"))
public class GameReview {

    public static final int COMMENT_MAX = 100;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "post_id", nullable = false, updatable = false)
    private Long postId;

    @Column(name = "reviewer_id", nullable = false, updatable = false)
    private Long reviewerId;

    @Column(name = "target_id", nullable = false, updatable = false)
    private Long targetId;

    @Enumerated(EnumType.STRING)
    @Column(name = "level_comparison", length = 10)
    private LevelComparison levelComparison;

    private Integer performance;

    @Column(length = COMMENT_MAX)
    private String comment;

    protected GameReview() {
    }

    public GameReview(long postId, long reviewerId, long targetId) {
        this.postId = postId;
        this.reviewerId = reviewerId;
        this.targetId = targetId;
    }

    /** 전체를 덮어쓴다. null인 항목은 남기지 않는다 (BR-63). */
    public void write(LevelComparison levelComparison, Integer performance, String comment) {
        this.levelComparison = levelComparison;
        this.performance = performance;
        this.comment = comment;
    }

    public void deleteComment() {
        this.comment = null;
    }

    public boolean isEmpty() {
        return levelComparison == null && performance == null && comment == null;
    }

    public Long getReviewerId() {
        return reviewerId;
    }

    public Long getTargetId() {
        return targetId;
    }

    public LevelComparison getLevelComparison() {
        return levelComparison;
    }

    public Integer getPerformance() {
        return performance;
    }

    public String getComment() {
        return comment;
    }
}
