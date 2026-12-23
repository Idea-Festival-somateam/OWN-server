package com.example.own.video.domain;

import com.example.own.user.domain.Sport;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.List;

/** 영상 분석 한 번과 그 결과 (PRD v2 BR-98, BR-100). 사진은 저장하지 않는다 (BR-101). */
@Entity
@Table(name = "video_analyses", indexes = {
        // 동작별 최신 결과
        @Index(name = "idx_video_analyses_user_motion", columnList = "user_id, motion, status, id"),
        // 끝내지 못한 분석 찾기
        @Index(name = "idx_video_analyses_status_created", columnList = "status, created_at")})
public class VideoAnalysis {

    /** 문장 목록 한 칸의 길이 */
    public static final int SENTENCES_MAX = 1000;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 40, columnDefinition = "varchar(40)")
    private VideoMotion motion;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private VideoAnalysisStatus status = VideoAnalysisStatus.ANALYZING;

    @Enumerated(EnumType.STRING)
    @Column(name = "failure_reason")
    private VideoFailureReason failureReason;

    @Column(name = "ready_score")
    private Integer ready;

    @Column(name = "motion_score")
    private Integer motionScore;

    @Column(name = "balance_score")
    private Integer balance;

    @Column(name = "finish_score")
    private Integer finish;

    @Enumerated(EnumType.STRING)
    private VideoConfidence confidence;

    @Convert(converter = SentencesConverter.class)
    @Column(length = SENTENCES_MAX)
    private List<String> strengths;

    @Convert(converter = SentencesConverter.class)
    @Column(length = SENTENCES_MAX)
    private List<String> improvements;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "finished_at")
    private Instant finishedAt;

    protected VideoAnalysis() {
    }

    public VideoAnalysis(long userId, VideoMotion motion, Instant createdAt) {
        this.userId = userId;
        this.motion = motion;
        this.createdAt = createdAt;
    }

    public void finish(VideoJudgement judgement, Instant now) {
        VideoScores scores = judgement.scores();
        this.status = VideoAnalysisStatus.DONE;
        this.ready = scores.ready();
        this.motionScore = scores.motion();
        this.balance = scores.balance();
        this.finish = scores.finish();
        this.confidence = judgement.confidence();
        this.strengths = judgement.strengths();
        this.improvements = judgement.improvements();
        this.finishedAt = now;
    }

    public void fail(VideoFailureReason reason, Instant now) {
        this.status = VideoAnalysisStatus.FAILED;
        this.failureReason = reason;
        this.finishedAt = now;
    }

    public boolean isAnalyzing() {
        return status == VideoAnalysisStatus.ANALYZING;
    }

    /** @return 끝나지 않았거나 실패했으면 null */
    public VideoScores getScores() {
        return status == VideoAnalysisStatus.DONE ? new VideoScores(ready, motionScore, balance, finish) : null;
    }

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public Sport getSport() {
        return motion.sport();
    }

    public VideoMotion getMotion() {
        return motion;
    }

    public VideoAnalysisStatus getStatus() {
        return status;
    }

    public VideoFailureReason getFailureReason() {
        return failureReason;
    }

    public VideoConfidence getConfidence() {
        return confidence;
    }

    public List<String> getStrengths() {
        return strengths;
    }

    public List<String> getImprovements() {
        return improvements;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getFinishedAt() {
        return finishedAt;
    }
}
