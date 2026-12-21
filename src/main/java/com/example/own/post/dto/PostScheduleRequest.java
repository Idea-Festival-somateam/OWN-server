package com.example.own.post.dto;

import com.example.own.user.domain.Region;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;

/**
 * PATCH /v1/posts/{postId}/schedule 요청 (contracts/api/03-posts.md). 일정과 장소 전체를 보낸다.
 * deadlineAt이 null이면 시작 시간에 마감된다 (BR-04). reopen은 재모집 여부를 물어야 하는 경우에만 쓰고, 그 밖에는 무시한다.
 */
public record PostScheduleRequest(
        @NotNull OffsetDateTime startAt,
        @NotNull OffsetDateTime endAt,
        OffsetDateTime deadlineAt,
        @NotNull Region region,
        @NotBlank @Size(max = 100) String place,
        Boolean reopen) {
}
