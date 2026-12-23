package com.example.own.club.dto;

import java.time.OffsetDateTime;

/**
 * GET /v1/me/clubs의 항목.
 *
 * @param myRole      가입한 클럽은 ClubRole, 신청 중인 클럽은 NONE
 * @param joinedAt    신청 중인 클럽은 null
 * @param joinRequest 가입한 클럽은 null
 */
public record MyClubResponse(ClubSummaryResponse club, String myRole, OffsetDateTime joinedAt,
                             MyJoinRequestResponse joinRequest) {
}
