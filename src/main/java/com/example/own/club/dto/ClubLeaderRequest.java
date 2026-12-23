package com.example.own.club.dto;

import jakarta.validation.constraints.NotNull;

/** PUT /v1/clubs/{clubId}/leader 요청. userId는 새 클럽장이다. 요청한 사람은 토큰에서 꺼낸다. */
public record ClubLeaderRequest(@NotNull Long userId) {
}
