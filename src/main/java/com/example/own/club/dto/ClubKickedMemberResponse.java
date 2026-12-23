package com.example.own.club.dto;

import java.time.OffsetDateTime;

/** GET /v1/clubs/{clubId}/kicked-members의 항목 */
public record ClubKickedMemberResponse(long userId, String nickname, String profileImageUrl, OffsetDateTime kickedAt) {
}
