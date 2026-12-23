package com.example.own.promotion.dto;

import jakarta.validation.constraints.NotNull;

/** PUT /v1/posts/{postId}/promotion/auto 요청 */
public record AutoPromotionRequest(@NotNull Boolean enabled) {
}
