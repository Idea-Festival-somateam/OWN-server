package com.example.own.moderation.dto;

import com.example.own.moderation.domain.ModerationCategory;
import java.util.List;

/** 요청한 메시지마다 하나씩, 요청한 순서대로 준다. */
public record ChatModerationResponse(List<Result> results) {

    public record Result(long messageId, boolean flagged, List<ModerationCategory> categories) {

        public static Result of(long messageId, List<ModerationCategory> categories) {
            return new Result(messageId, !categories.isEmpty(), categories);
        }
    }
}
