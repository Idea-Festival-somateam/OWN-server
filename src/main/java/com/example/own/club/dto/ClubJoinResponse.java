package com.example.own.club.dto;

import com.example.own.club.domain.ClubJoinRequest;
import com.example.own.club.domain.ClubRole;

/**
 * POST /v1/clubs/{clubId}/members 응답 (contracts/api/09-club.md). 앱은 joinType이 아니라 result로 다음 화면을 정한다.
 *
 * @param myRole      ClubRole 또는 NONE
 * @param joinRequest 대기 중인 내 신청. result가 JOINED면 null
 */
public record ClubJoinResponse(long clubId, JoinResult result, String myRole, MyJoinRequestResponse joinRequest) {

    public enum JoinResult {
        /** 클럽 멤버다 */
        JOINED,
        /** 승인을 기다린다 */
        REQUESTED
    }

    /** 새로 가입하거나 신청했으면 created가 true(201), 이미 멤버거나 신청 중이었으면 false(200) */
    public record Outcome(ClubJoinResponse body, boolean created) {
    }

    public static ClubJoinResponse joined(long clubId, ClubRole role) {
        return new ClubJoinResponse(clubId, JoinResult.JOINED, role.name(), null);
    }

    public static ClubJoinResponse requested(ClubJoinRequest request) {
        return new ClubJoinResponse(request.getClubId(), JoinResult.REQUESTED, ClubRole.NOT_A_MEMBER,
                MyJoinRequestResponse.of(request));
    }
}
