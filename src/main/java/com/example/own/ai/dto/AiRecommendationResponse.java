package com.example.own.ai.dto;

import com.example.own.post.dto.PostSummaryResponse;
import java.util.List;

/**
 * AI 챗봇 추천 응답. reply와 reason은 Claude가 쓴 글이고, post는 Claude가 쓴 것이 아니라 DB 값이다 (PRD BR-24).
 */
public record AiRecommendationResponse(String reply, List<Item> recommendations) {

    public record Item(PostSummaryResponse post, String reason) {
    }
}
