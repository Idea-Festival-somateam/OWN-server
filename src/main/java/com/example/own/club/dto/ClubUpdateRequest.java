package com.example.own.club.dto;

import com.example.own.club.domain.ClubJoinType;
import com.example.own.club.domain.ClubPolicy;
import com.example.own.user.domain.Region;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Null;
import jakarta.validation.constraints.Size;

/**
 * PATCH /v1/clubs/{clubId} 요청 (contracts/api/09-club.md). 보낸 필드만 바뀐다. 빼거나 null을 보내면 그대로다.
 * description과 imageUrl은 빈 문자열을 보내면 지운다.
 *
 * @param sport      받지 않는다. 종목은 바꿀 수 없어서(BR-31) 값을 보내면 무시하지 않고 INVALID_REQUEST로 알린다
 * @param sportOther 받지 않는다. sport와 같다
 */
public record ClubUpdateRequest(
        String name,
        Region region,
        @Size(max = ClubPolicy.DESCRIPTION_MAX_LENGTH) String description,
        String imageUrl,
        Integer capacity,
        ClubJoinType joinType,
        @Schema(hidden = true) @Null Object sport,
        @Schema(hidden = true) @Null Object sportOther) {
}
