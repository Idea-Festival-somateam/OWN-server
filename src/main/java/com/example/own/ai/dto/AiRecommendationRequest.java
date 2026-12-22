package com.example.own.ai.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * AI 챗봇 추천 요청 (contracts/api/04-recommendation-ai.md의 POST /v1/ai/recommendations).
 * 500자 초과는 여기서 막지 않고 서비스가 MESSAGE_TOO_LONG으로 알린다 (계약의 에러 코드를 지키려고).
 */
public record AiRecommendationRequest(@NotBlank String message) {
}
