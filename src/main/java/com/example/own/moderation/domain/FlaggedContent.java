package com.example.own.moderation.domain;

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
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * 걸린 글의 원문 (PRD v2 BR-85). 30일 뒤 줄을 지운다. 쓴 사람과 해제 요청을 받은 클럽장만 본다.
 * 원문은 로그, 알림, 예외 메시지에 넣지 않는다.
 */
@Entity
@Table(name = "flagged_contents",
        indexes = {
                @Index(name = "idx_flagged_contents_strike", columnList = "strike_id"),
                @Index(name = "idx_flagged_contents_flagged_at", columnList = "flagged_at")
        })
public class FlaggedContent {

    public static final Duration KEEP_FOR = Duration.ofDays(30);

    /** 채팅 메시지는 1000자까지다. 이모지처럼 두 칸을 쓰는 글자도 들어가게 넉넉히 잡는다 */
    public static final int CONTENT_MAX = 2000;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "strike_id", nullable = false, updatable = false)
    private Long strikeId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 20)
    private FlaggedSource source;

    @Column(nullable = false, updatable = false, length = CONTENT_MAX)
    private String content;

    @Convert(converter = ModerationCategoriesConverter.class)
    @Column(nullable = false, updatable = false, length = 60)
    private List<ModerationCategory> categories;

    @Column(name = "flagged_at", nullable = false, updatable = false)
    private Instant flaggedAt;

    protected FlaggedContent() {
    }

    public FlaggedContent(ModerationStrike strike, FlaggedSource source, String content,
                          List<ModerationCategory> categories) {
        this.strikeId = strike.getId();
        this.source = source;
        this.content = content;
        this.categories = List.copyOf(categories);
        this.flaggedAt = strike.getFlaggedAt();
    }

    public FlaggedSource getSource() {
        return source;
    }

    public String getContent() {
        return content;
    }

    public List<ModerationCategory> getCategories() {
        return categories;
    }

    public Instant getFlaggedAt() {
        return flaggedAt;
    }
}
