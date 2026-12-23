package com.example.own.club.dto;

import jakarta.validation.constraints.NotNull;

/** POST /v1/clubs/{clubId}/alliance-requests 요청. targetClubId는 상대 클럽이다. */
public record AllianceRequestCreateRequest(@NotNull Long targetClubId) {
}
