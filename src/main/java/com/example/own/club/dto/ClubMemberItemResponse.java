package com.example.own.club.dto;

import com.example.own.club.domain.ClubRole;
import java.time.OffsetDateTime;

/** GET /v1/clubs/{clubId}/members의 항목 */
public record ClubMemberItemResponse(long userId, String nickname, String profileImageUrl, ClubRole role,
                                     OffsetDateTime joinedAt) {
}
