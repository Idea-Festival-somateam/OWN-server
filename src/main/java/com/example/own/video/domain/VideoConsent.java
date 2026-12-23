package com.example.own.video.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** AI 영상 분석에 동의한 기록 (PRD v2 BR-109). 한 번만 받는다. */
@Entity
@Table(name = "video_consents")
public class VideoConsent {

    @Id
    @Column(name = "user_id")
    private Long userId;

    @Column(name = "consented_at", nullable = false, updatable = false)
    private Instant consentedAt;

    protected VideoConsent() {
    }

    public VideoConsent(long userId, Instant consentedAt) {
        this.userId = userId;
        this.consentedAt = consentedAt;
    }

    public Instant getConsentedAt() {
        return consentedAt;
    }
}
