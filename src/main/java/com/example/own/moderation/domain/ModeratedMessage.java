package com.example.own.moderation.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Persistable;

/**
 * 검사를 마친 채팅 메시지의 결과. Nest가 같은 메시지를 다시 보내면 이 결과를 그대로 주고 횟수에 넣지 않는다.
 * 원문은 담지 않는다. 다시 보내는 일은 곧바로 일어나므로 30일 뒤 지운다.
 */
@Entity
@Table(name = "moderated_messages",
        indexes = @Index(name = "idx_moderated_messages_checked_at", columnList = "checked_at"))
public class ModeratedMessage implements Persistable<Long> {

    public static final Duration KEEP_FOR = Duration.ofDays(30);

    /** Nest의 메시지 ID */
    @Id
    @Column(name = "message_id")
    private Long messageId;

    @Convert(converter = ModerationCategoriesConverter.class)
    @Column(nullable = false, updatable = false, length = 60)
    private List<ModerationCategory> categories;

    @Column(name = "checked_at", nullable = false, updatable = false)
    private Instant checkedAt;

    protected ModeratedMessage() {
    }

    public ModeratedMessage(long messageId, List<ModerationCategory> categories, Instant checkedAt) {
        this.messageId = messageId;
        this.categories = List.copyOf(categories);
        this.checkedAt = checkedAt;
    }

    @Override
    public Long getId() {
        return messageId;
    }

    /** 고치지 않고 새로 넣기만 한다. 저장하기 전에 한 번 더 조회하지 않게 한다 */
    @Override
    public boolean isNew() {
        return true;
    }

    public List<ModerationCategory> getCategories() {
        return categories;
    }
}
