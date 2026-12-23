package com.example.own.review.dto;

/** PUT /v1/posts/{postId}/mvp-vote. userId가 null이면 투표를 취소한다. */
public record MvpVoteRequest(Long userId) {
}
