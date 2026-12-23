package com.example.own.promotion.dto;

import com.example.own.promotion.domain.Promotion;
import com.example.own.promotion.domain.PromotionAudience;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** POST /v1/posts/{postId}/promotion 요청. 문구는 앞뒤 공백을 뺀 뒤 센다. */
public record PromotionRequest(
        @NotEmpty List<@NotNull PromotionAudience> audiences,
        @NotNull @Size(min = 1, max = Promotion.MESSAGE_MAX) String message) {

    public PromotionRequest {
        message = message == null ? null : message.strip();
    }
}
