package com.example.own.club.dto;

import com.example.own.club.domain.Club;
import com.example.own.club.domain.ClubJoinRequestStatus;
import com.example.own.club.domain.ClubJoinType;
import com.example.own.global.config.ClockConfig;
import com.example.own.user.domain.Region;
import com.example.own.user.domain.Sport;
import com.example.own.user.domain.User;
import java.time.OffsetDateTime;

/**
 * ClubDetail (contracts/api/09-club.md의 클럽 객체). 시각은 +09:00으로 준다.
 * 멤버 목록은 넣지 않는다. 클럽 멤버만 볼 수 있다 (PRD v2 BR-48).
 *
 * @param myRole        ClubRole 또는 NONE. 로그인하지 않았으면 null
 * @param myJoinRequest 내 대기 중인 가입 신청. 없거나 로그인하지 않았으면 null
 * @param joinable      지금 가입하거나 신청할 수 있는지. 로그인하지 않았거나 이미 멤버거나 이미 신청 중이면 null
 */
public record ClubDetailResponse(
        long clubId,
        String name,
        Sport sport,
        String sportOther,
        Region region,
        String imageUrl,
        int memberCount,
        int capacity,
        ClubJoinType joinType,
        String description,
        Leader leader,
        String myRole,
        MyJoinRequest myJoinRequest,
        Joinable joinable,
        OffsetDateTime createdAt) {

    public record Leader(long userId, String nickname, String profileImageUrl) {
    }

    public record MyJoinRequest(long requestId, ClubJoinRequestStatus status, OffsetDateTime createdAt,
                                OffsetDateTime expiresAt) {
    }

    /** reason은 CLUB_FULL, CLUB_KICKED 중 하나다. 가입할 수 있으면 null */
    public record Joinable(boolean available, String reason) {
    }

    /** 보는 사람에 따라 달라지는 myRole, myJoinRequest, joinable은 {@code ClubDetailAssembler}가 계산해서 넘긴다. */
    public static ClubDetailResponse of(Club club, User leader, String myRole, MyJoinRequest myJoinRequest,
                                        Joinable joinable) {
        return new ClubDetailResponse(
                club.getId(),
                club.getName(),
                club.getSport(),
                club.getSportOther(),
                club.getRegion(),
                club.getImageUrl(),
                club.getMemberCount(),
                club.getCapacity(),
                club.getJoinType(),
                club.getDescription(),
                new Leader(leader.getId(), leader.getNickname(), leader.getProfileImageUrl()),
                myRole,
                myJoinRequest,
                joinable,
                ClockConfig.toSeoul(club.getCreatedAt()));
    }
}
