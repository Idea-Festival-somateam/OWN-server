package com.example.own.recommendation.dto;

import com.example.own.post.dto.PostSummaryResponse;

/** 조건 추천 한 건 (contracts/api/04-recommendation-ai.md의 GET /v1/recommendations). */
public record RecommendationResponse(PostSummaryResponse post, int score, Matched matched) {

    public record Matched(boolean level, boolean dayType, boolean timeSlot) {
    }
}
