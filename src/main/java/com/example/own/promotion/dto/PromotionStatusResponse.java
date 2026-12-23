package com.example.own.promotion.dto;

import com.example.own.promotion.domain.PromotionAudience;
import java.util.List;

/**
 * GET /v1/posts/{postId}/promotion 응답.
 *
 * @param sent      이미 보냈으면 그 홍보, 아니면 null
 * @param audiences 네 가지 대상을 모두 담는다
 */
public record PromotionStatusResponse(long postId, boolean autoEnabled, PromotionResponse sent,
                                      List<Audience> audiences) {

    /** @param expectedCount 이 대상만 골랐을 때 지금 받을 수. 보낼 때 다시 고르므로 달라질 수 있다 */
    public record Audience(PromotionAudience type, boolean available, int expectedCount) {
    }
}
