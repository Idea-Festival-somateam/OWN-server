package com.example.own.club.service;

import com.example.own.club.domain.Club;
import com.example.own.club.domain.ClubJoinType;
import com.example.own.club.domain.ClubMember;
import com.example.own.club.domain.ClubRole;
import com.example.own.club.dto.ClubDetailResponse;
import com.example.own.club.dto.ClubDetailResponse.Joinable;
import com.example.own.club.dto.MyJoinRequestResponse;
import com.example.own.club.repository.ClubJoinRequestRepository;
import com.example.own.club.repository.ClubKickedMemberRepository;
import com.example.own.club.repository.ClubMemberRepository;
import com.example.own.global.error.ErrorCode;
import com.example.own.user.domain.User;
import com.example.own.user.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import org.springframework.stereotype.Component;

/** 클럽 상세 응답을 만든다. 만들기·보기·수정이 모두 같은 모양의 ClubDetail을 돌려주므로 한곳에서 만든다. */
@Component
class ClubDetailAssembler {

    private final ClubMemberRepository members;
    private final ClubJoinRequestRepository joinRequests;
    private final ClubKickedMemberRepository kickedMembers;
    private final UserRepository users;
    private final Clock clock;

    ClubDetailAssembler(ClubMemberRepository members, ClubJoinRequestRepository joinRequests,
                        ClubKickedMemberRepository kickedMembers, UserRepository users,
                        Clock clock) {
        this.members = members;
        this.joinRequests = joinRequests;
        this.kickedMembers = kickedMembers;
        this.users = users;
        this.clock = clock;
    }

    /** @param viewerId 보는 사람. 로그인하지 않았으면 null */
    ClubDetailResponse assemble(Club club, Long viewerId) {
        User leader = members.findByClubIdAndRole(club.getId(), ClubRole.LEADER)
                .flatMap(member -> users.findById(member.getUserId()))
                .orElseThrow(() -> new IllegalStateException("클럽장이 없는 클럽이다: clubId=" + club.getId()));
        if (viewerId == null) {
            return ClubDetailResponse.of(club, leader, null, null, null);
        }
        ClubRole role = members.findByClubIdAndUserId(club.getId(), viewerId).map(ClubMember::getRole).orElse(null);
        if (role != null) {
            return ClubDetailResponse.of(club, leader, role.name(), null, null);
        }
        Instant now = clock.instant();
        MyJoinRequestResponse myJoinRequest = joinRequests.findByClubIdAndPendingUserId(club.getId(), viewerId)
                .filter(request -> request.isWaiting(now))
                .map(MyJoinRequestResponse::of)
                .orElse(null);
        // '바로 가입'으로 바뀐 클럽이면 신청 중이어도 가입을 다시 눌러 들어올 수 있어서 joinable을 준다 (BR-36)
        boolean onlyWaiting = myJoinRequest != null && club.getJoinType() == ClubJoinType.APPROVAL;
        return ClubDetailResponse.of(club, leader, ClubRole.NOT_A_MEMBER, myJoinRequest,
                onlyWaiting ? null : joinable(club, viewerId));
    }

    /**
     * 멤버가 아닌 사람이 가입하거나 신청할 수 있는지. '승인 후 가입'은 정원이 차도 신청을 받는다 (PRD v2 BR-33).
     * 강퇴된 사람은 정원과 상관없이 CLUB_KICKED다 (BR-46).
     */
    private Joinable joinable(Club club, long viewerId) {
        if (kickedMembers.existsByClubIdAndUserId(club.getId(), viewerId)) {
            return new Joinable(false, ErrorCode.CLUB_KICKED.name());
        }
        if (club.getJoinType() == ClubJoinType.INSTANT && club.isFull()) {
            return new Joinable(false, ErrorCode.CLUB_FULL.name());
        }
        return new Joinable(true, null);
    }
}
