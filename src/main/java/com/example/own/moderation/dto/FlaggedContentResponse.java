package com.example.own.moderation.dto;

import com.example.own.global.config.ClockConfig;
import com.example.own.moderation.domain.FlaggedContent;
import com.example.own.moderation.domain.FlaggedSource;
import com.example.own.moderation.domain.ModerationCategory;
import java.time.OffsetDateTime;
import java.util.List;

/** 걸린 글의 원문과 AI가 고른 항목. 어느 방이나 모임에서 썼는지는 주지 않는다. */
public record FlaggedContentResponse(FlaggedSource source, String content, List<ModerationCategory> categories,
                                     OffsetDateTime flaggedAt) {

    public static FlaggedContentResponse of(FlaggedContent flagged) {
        return new FlaggedContentResponse(flagged.getSource(), flagged.getContent(), flagged.getCategories(),
                ClockConfig.toSeoul(flagged.getFlaggedAt()));
    }
}
