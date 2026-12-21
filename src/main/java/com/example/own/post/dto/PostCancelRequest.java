package com.example.own.post.dto;

import jakarta.validation.constraints.Size;

/** POST /v1/posts/{postId}/cancel 요청 (contracts/api/03-posts.md). reason은 선택이고 100자 이하다. 본문 자체를 생략해도 된다. */
public record PostCancelRequest(@Size(max = 100) String reason) {
}
