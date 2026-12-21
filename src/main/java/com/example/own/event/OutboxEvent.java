package com.example.own.event;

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
 * 보낼 이벤트를 본 작업과 같은 트랜잭션에서 저장해 두는 Outbox 행 (PRD 13장).
 * 같은 eventId와 같은 JSON으로 다시 발행해야 해서 완성된 JSON 문자열을 그대로 보관한다.
 */
@Entity
@Table(name = "outbox_event", indexes = @Index(name = "idx_outbox_status_next", columnList = "status, nextAttemptAt"))
public class OutboxEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 36)
    private String eventId;

    @Column(nullable = false, length = 50)
    private String type;

    @Column(nullable = false, length = 4000)
    private String message;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private OutboxStatus status;

    /** 지금까지 발행을 시도한 횟수 (처음 발행 포함) */
    @Column(nullable = false)
    private int attempts;

    @Column(nullable = false)
    private Instant nextAttemptAt;

    @Column(nullable = false)
    private Instant createdAt;

    private Instant publishedAt;

    protected OutboxEvent() {
    }

    static OutboxEvent pending(OwnEvent event, String message, Instant now, Instant firstRetryAt) {
        OutboxEvent row = new OutboxEvent();
        row.eventId = event.eventId().toString();
        row.type = event.type();
        row.message = message;
        row.status = OutboxStatus.PENDING;
        row.attempts = 0;
        row.nextAttemptAt = firstRetryAt;
        row.createdAt = now;
        return row;
    }

    void markPublished(Instant now) {
        attempts++;
        status = OutboxStatus.PUBLISHED;
        publishedAt = now;
    }

    /** 발행 실패 또는 받은 구독자 0. 최대 횟수에 닿으면 FAILED로 둔다. */
    void markAttemptFailed(Instant nextAttemptAt, int maxAttempts) {
        attempts++;
        if (attempts >= maxAttempts) {
            status = OutboxStatus.FAILED;
        } else {
            this.nextAttemptAt = nextAttemptAt;
        }
    }

    public Long getId() {
        return id;
    }

    public String getEventId() {
        return eventId;
    }

    public String getType() {
        return type;
    }

    public String getMessage() {
        return message;
    }

    public OutboxStatus getStatus() {
        return status;
    }

    public int getAttempts() {
        return attempts;
    }

    public Instant getNextAttemptAt() {
        return nextAttemptAt;
    }

    public Instant getPublishedAt() {
        return publishedAt;
    }
}
