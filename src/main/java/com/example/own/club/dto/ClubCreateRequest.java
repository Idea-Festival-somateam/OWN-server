package com.example.own.club.dto;

import com.example.own.club.domain.ClubJoinType;
import com.example.own.club.domain.ClubPolicy;
import com.example.own.user.domain.Region;
import com.example.own.user.domain.Sport;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * POST /v1/clubs 요청 (contracts/api/09-club.md). 필수값과 소개 길이는 여기서, 나머지 규칙은 ClubPolicy에서 검증한다.
 * 클럽장은 요청에 없다. 인증 토큰에서 꺼낸다.
 *
 * @param description 선택. 글자 수는 자기소개와 같이 UTF-16 길이로 센다. 빈 문자열이면 소개가 없는 것이다
 * @param imageUrl    선택. 본인이 POST /v1/clubs/images로 올리고 받은 주소. 빈 문자열이면 사진이 없는 것이다
 */
public record ClubCreateRequest(
        @NotNull String name,
        @NotNull Sport sport,
        String sportOther,
        @NotNull Region region,
        @Size(max = ClubPolicy.DESCRIPTION_MAX_LENGTH) String description,
        String imageUrl,
        @NotNull Integer capacity,
        @NotNull ClubJoinType joinType) {
}
