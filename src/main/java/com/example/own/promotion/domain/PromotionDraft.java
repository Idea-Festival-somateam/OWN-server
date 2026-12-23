package com.example.own.promotion.domain;

/**
 * 홍보 문구 초안. POST /v1/posts/{postId}/promotion/draft의 응답이기도 하다.
 *
 * @param aiGenerated AI가 썼으면 true, 정해진 문구면 false
 */
public record PromotionDraft(String message, boolean aiGenerated) {
}
