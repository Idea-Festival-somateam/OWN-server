package com.example.own.review.dto;

import com.example.own.review.domain.GameReview;
import com.example.own.review.domain.LevelComparison;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/** PUT /v1/posts/{postId}/reviews/{userId}. 전체를 덮어쓰고, null인 항목은 남기지 않는다. 댓글 앞뒤 공백은 뺀다. */
public record ReviewRequest(
        LevelComparison levelComparison,
        @Min(1) @Max(5) Integer performance,
        @Size(max = GameReview.COMMENT_MAX) String comment) {

    public ReviewRequest {
        if (comment != null) {
            comment = comment.strip();
            if (comment.isEmpty()) {
                comment = null;
            }
        }
    }
}
