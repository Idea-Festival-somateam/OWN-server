package com.example.own.notification.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * 앱 내 알림 하나 (contracts/api/05-mypage-notification.md의 GET /v1/notifications 항목).
 * 제목과 본문은 만들 때의 문구 그대로 저장한다. 나중에 글 제목이 바뀌어도 받은 알림은 그대로다.
 * 모집글 알림은 postId, 메시지 요청 알림은 requestId, 클럽 알림은 clubId가 있다. 경기 기록과 클럽 홍보 알림은 postId와 clubId가 있고,
 * OWN 등급과 경고·타임아웃 알림은 셋 다 없다.
 */
@Entity
@Table(name = "notifications",
        indexes = {
                // 알림 목록은 받는 사람의 알림을 최신순(id 역순)으로 읽는다
                @Index(name = "idx_notifications_user_id_id", columnList = "user_id, id"),
                // 안 읽은 알림 수와 모두 읽음
                @Index(name = "idx_notifications_user_read", columnList = "user_id, is_read"),
                // 오늘 받은 추천 모임 알림 수 (PRD v2 BR-91)
                @Index(name = "idx_notifications_user_type_created", columnList = "user_id, type, created_at")})
public class Notification {

    public static final int TITLE_MAX = 50;
    public static final int BODY_MAX = 255;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private NotificationType type;

    @Column(nullable = false, length = TITLE_MAX, updatable = false)
    private String title;

    @Column(nullable = false, length = BODY_MAX, updatable = false)
    private String body;

    @Column(name = "post_id", updatable = false)
    private Long postId;

    @Column(name = "request_id", updatable = false)
    private Long requestId;

    /** 받는 사람의 클럽. 앱이 그 클럽 화면으로 간다 */
    @Column(name = "club_id", updatable = false)
    private Long clubId;

    /** 끝난 영상 분석. 결과를 지워도 알림은 남는다 */
    @Column(name = "analysis_id", updatable = false)
    private Long analysisId;

    /** 본문에 AI가 쓴 문구가 들어 있는지 (PRD v2 BR-114) */
    @Column(name = "ai_generated", nullable = false, updatable = false)
    private boolean aiGenerated;

    /** READ는 MySQL 예약어라 컬럼 이름을 is_read로 둔다 */
    @Column(name = "is_read", nullable = false)
    private boolean read;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Notification() {
    }

    public Notification(long userId, NotificationType type, String title, String body, Long postId, Long requestId,
                        Long clubId, boolean aiGenerated, Long analysisId, Instant createdAt) {
        this.analysisId = analysisId;
        this.userId = userId;
        this.type = type;
        this.title = title;
        this.body = body;
        this.postId = postId;
        this.requestId = requestId;
        this.clubId = clubId;
        this.aiGenerated = aiGenerated;
        this.read = false;
        this.createdAt = createdAt;
    }

    /** 이미 읽었어도 그대로 둔다 */
    public void markRead() {
        this.read = true;
    }

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public NotificationType getType() {
        return type;
    }

    public String getTitle() {
        return title;
    }

    public String getBody() {
        return body;
    }

    public Long getPostId() {
        return postId;
    }

    public Long getRequestId() {
        return requestId;
    }

    public Long getClubId() {
        return clubId;
    }

    public Long getAnalysisId() {
        return analysisId;
    }

    public boolean isAiGenerated() {
        return aiGenerated;
    }

    public boolean isRead() {
        return read;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
