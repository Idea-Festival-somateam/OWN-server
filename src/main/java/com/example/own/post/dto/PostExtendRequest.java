package com.example.own.post.dto;

import jakarta.validation.constraints.NotNull;
import java.time.OffsetDateTime;

/** POST /v1/posts/{postId}/extend 요청 (contracts/api/03-posts.md). 마감만 미룬다. */
public record PostExtendRequest(@NotNull OffsetDateTime deadlineAt) {
}
