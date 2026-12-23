package com.example.own.promotion.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * 보낸 홍보. 모집글 하나에 한 번만 보내서 모집글 번호가 기본 키다 (PRD v2 BR-92). 자동 홍보와 직접 홍보를 합쳐서 센다.
 */
@Entity
@Table(name = "promotions")
public class Promotion {

    /** 홍보 문구 최대 길이 (BR-94) */
    public static final int MESSAGE_MAX = 200;

    @Id
    @Column(name = "post_id")
    private Long postId;

    /** 보낸 사람. 자동 홍보면 작성자 */
    @Column(name = "sender_id", nullable = false, updatable = false)
    private Long senderId;

    /** 자동 홍보인지 (BR-93) */
    @Column(name = "is_auto", nullable = false, updatable = false)
    private boolean auto;

    @Column(nullable = false, updatable = false, length = MESSAGE_MAX)
    private String message;

    /** AI가 쓴 문구를 고치지 않고 보냈는지 (BR-114) */
    @Column(name = "ai_generated", nullable = false, updatable = false)
    private boolean aiGenerated;

    @Column(name = "user_count", nullable = false, updatable = false)
    private int userCount;

    @Column(name = "club_count", nullable = false, updatable = false)
    private int clubCount;

    @Column(name = "sent_at", nullable = false, updatable = false)
    private Instant sentAt;

    protected Promotion() {
    }

    public Promotion(long postId, long senderId, boolean auto, String message, boolean aiGenerated, int userCount,
                     int clubCount, Instant sentAt) {
        this.postId = postId;
        this.senderId = senderId;
        this.auto = auto;
        this.message = message;
        this.aiGenerated = aiGenerated;
        this.userCount = userCount;
        this.clubCount = clubCount;
        this.sentAt = sentAt;
    }

    public Long getPostId() {
        return postId;
    }

    public Long getSenderId() {
        return senderId;
    }

    public boolean isAuto() {
        return auto;
    }

    public String getMessage() {
        return message;
    }

    public boolean isAiGenerated() {
        return aiGenerated;
    }

    public int getUserCount() {
        return userCount;
    }

    public int getClubCount() {
        return clubCount;
    }

    public Instant getSentAt() {
        return sentAt;
    }
}
