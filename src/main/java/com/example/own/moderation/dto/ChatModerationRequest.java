package com.example.own.moderation.dto;

import com.example.own.moderation.domain.FlaggedContent;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;
import java.util.List;

/** POST /internal/v1/moderation/chat-messages (contracts/api/07-server-to-server.md) */
public record ChatModerationRequest(@NotNull @Size(min = 1, max = 20) List<@NotNull @Valid Message> messages) {

    public record Message(@NotNull Long messageId, @NotNull RoomType roomType, @NotNull Long userId,
                          @NotNull @Size(max = FlaggedContent.CONTENT_MAX) String content,
                          @NotNull OffsetDateTime createdAt) {

        /** 로그에 원문이 섞이지 않게 뺀다 */
        @Override
        public String toString() {
            return "Message[messageId=" + messageId + "]";
        }
    }

    /** 1:1 방(DIRECT)은 검사하지 않는다 (PRD v2 BR-77). 여기에 없는 값이 오면 INVALID_REQUEST다 */
    public enum RoomType {
        GROUP, CLUB, ALLIANCE
    }
}
