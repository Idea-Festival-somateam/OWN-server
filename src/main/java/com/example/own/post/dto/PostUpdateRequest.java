package com.example.own.post.dto;

import com.example.own.post.domain.PostConditions;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * PATCH /v1/posts/{postId} 요청 (contracts/api/03-posts.md). 보낸 필드만 바뀐다. 보내지 않았거나 null이면 그대로 둔다.
 * conditions는 보내면 통째로 바뀐다 (값이 null이면 그 조건이 없어진다). 모든 조건을 없애려면 값을 모두 null로 보낸다.
 * imageUrls는 보내면 통째로 바뀐다. 빈 배열이면 사진을 모두 없앤다.
 * 일정과 장소는 /schedule에서 바꾼다. 여기서 보낸 다른 필드는 무시한다.
 */
public record PostUpdateRequest(
        @Size(max = 40) @Pattern(regexp = ".*\\S.*") String title,
        @Size(max = 1000) @Pattern(regexp = ".*\\S.*") String description,
        Integer capacity,
        @Valid PostCreateRequest.Conditions conditions,
        List<@jakarta.validation.constraints.NotBlank @Size(max = 500) String> imageUrls) {

    public PostConditions conditionsOrNull() {
        return conditions == null ? null : conditions.toDomain();
    }
}
