package com.example.own.promotion.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** 아직 보내지 않은 홍보의 준비 상태: 자동 홍보를 켰는지와 마지막 문구 초안 (PRD v2 BR-93). 만든 적 없으면 둘 다 없는 것이다. */
@Entity
@Table(name = "promotion_plans")
public class PromotionPlan {

    @Id
    @Column(name = "post_id")
    private Long postId;

    @Column(name = "auto_enabled", nullable = false)
    private boolean autoEnabled;

    /** 마지막 초안. 받은 적 없으면 null */
    @Column(name = "draft_message", length = Promotion.MESSAGE_MAX)
    private String draftMessage;

    /** 마지막 초안을 AI가 썼는지. 정해진 문구면 false */
    @Column(name = "draft_ai_generated", nullable = false)
    private boolean draftAiGenerated;

    protected PromotionPlan() {
    }

    public PromotionPlan(long postId) {
        this.postId = postId;
    }

    public void changeAuto(boolean enabled) {
        this.autoEnabled = enabled;
    }

    public void rememberDraft(PromotionDraft draft) {
        this.draftMessage = draft.message();
        this.draftAiGenerated = draft.aiGenerated();
    }

    /** @return 이 문구가 마지막 초안 그대로면 그 초안, 고쳤거나 초안이 없으면 null */
    public PromotionDraft unchangedDraft(String message) {
        return message.equals(draftMessage) ? new PromotionDraft(draftMessage, draftAiGenerated) : null;
    }

    public Long getPostId() {
        return postId;
    }

    public boolean isAutoEnabled() {
        return autoEnabled;
    }
}
