package com.example.own.promotion.dto;

import com.example.own.global.config.ClockConfig;
import com.example.own.promotion.domain.Promotion;
import java.time.OffsetDateTime;

/** 보낸 홍보 (contracts/api/12-promotion.md). userCount는 받은 개인 수, clubCount는 받은 클럽 수 */
public record PromotionResponse(OffsetDateTime sentAt, boolean auto, String message, boolean aiGenerated,
                                int userCount, int clubCount) {

    public static PromotionResponse from(Promotion p) {
        return new PromotionResponse(ClockConfig.toSeoul(p.getSentAt()), p.isAuto(), p.getMessage(),
                p.isAiGenerated(), p.getUserCount(), p.getClubCount());
    }
}
