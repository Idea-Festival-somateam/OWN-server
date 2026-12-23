package com.example.own.club.service;

import com.example.own.club.domain.Club;
import com.example.own.club.domain.ClubMember;
import com.example.own.club.domain.ClubRole;
import com.example.own.club.repository.ClubAllianceRepository;
import com.example.own.club.repository.ClubKickedMemberRepository;
import com.example.own.club.repository.ClubMemberRepository;
import com.example.own.club.repository.ClubRepository;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import java.util.Collection;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * 모집글 쪽에서 클럽을 볼 때 쓰는 창구 (PRD v2 BR-30, BR-41, BR-46, BR-51, BR-113).
 * 클럽과 모집글을 함께 잠글 때는 언제나 클럽 행을 먼저 잠근다. 순서가 섞이면 교착 상태가 생긴다.
 */
@Component
public class ClubPostAccess {

    /** 그 사람이 가입한 클럽, 그 클럽들과 연합한 클럽, 강퇴된 클럽 */
    public record Standing(Set<Long> memberClubIds, Set<Long> alliedClubIds, Set<Long> kickedClubIds) {

        /** 멤버만 모집글에 참가할 수 있는 클럽. 가입한 클럽과 연합 클럽이다 (BR-30, BR-51) */
        public Set<Long> membersOnlyClubIds() {
            Set<Long> all = new HashSet<>(memberClubIds);
            all.addAll(alliedClubIds);
            return all;
        }

        /** 가입하지 않았지만 연합 클럽 멤버라서 그 클럽의 멤버만 모집글에 참가할 자격이 있는지 */
        public boolean onlyViaAlliance(long clubId) {
            return alliedClubIds.contains(clubId) && !memberClubIds.contains(clubId)
                    && !kickedClubIds.contains(clubId);
        }
    }

    private final ClubRepository clubs;
    private final ClubMemberRepository members;
    private final ClubKickedMemberRepository kickedMembers;
    private final ClubStaffCheck staffCheck;
    private final ClubAllianceRepository alliances;

    ClubPostAccess(ClubRepository clubs, ClubMemberRepository members, ClubKickedMemberRepository kickedMembers,
                   ClubStaffCheck staffCheck, ClubAllianceRepository alliances) {
        this.alliances = alliances;
        this.clubs = clubs;
        this.members = members;
        this.kickedMembers = kickedMembers;
        this.staffCheck = staffCheck;
    }

    /**
     * 클럽 이름으로 글을 쓸 수 있는지 본다. 해체·강퇴·운영진 해제와 겹치지 않게 클럽 행을 잠근다.
     *
     * @throws BusinessException CLUB_NOT_FOUND, NOT_CLUB_STAFF
     */
    public Club lockForWriting(long clubId, long userId) {
        Club club = clubs.findByIdForUpdate(clubId)
                .orElseThrow(() -> new BusinessException(ErrorCode.CLUB_NOT_FOUND));
        staffCheck.require(clubId, userId);
        return club;
    }

    /** 참가 확정이 강퇴·해체와 겹치지 않게 클럽 행을 잠근다. 해체된 클럽이면 아무것도 하지 않는다. */
    public void lock(long clubId) {
        clubs.findByIdForUpdate(clubId);
    }

    public boolean exists(long clubId) {
        return clubs.existsById(clubId);
    }

    /** @return 지금 역할. 멤버가 아니면 비어 있다 */
    public Optional<ClubRole> roleOf(long clubId, long userId) {
        return members.findByClubIdAndUserId(clubId, userId).map(member -> member.getRole());
    }

    /** @return 클럽장의 사용자 번호. 해체된 클럽이면 비어 있다 */
    public Optional<Long> leaderOf(long clubId) {
        return members.findByClubIdAndRole(clubId, ClubRole.LEADER).map(ClubMember::getUserId);
    }

    /** @return 주어진 사람 중 지금 멤버인 사람의 멤버 번호. 나갔다가 다시 가입하면 번호가 바뀐다 */
    public Map<Long, Long> memberIdsOf(long clubId, Collection<Long> userIds) {
        return members.findByClubIdAndUserIdIn(clubId, userIds).stream()
                .collect(Collectors.toMap(ClubMember::getUserId, ClubMember::getId));
    }

    public Set<Long> memberUserIds(long clubId) {
        return members.findUserIds(clubId);
    }

    /** 그 클럽에서 강퇴된 사람 */
    public Set<Long> kickedUserIds(long clubId) {
        return kickedMembers.findUserIds(clubId);
    }

    public Standing standingOf(long userId) {
        Set<Long> joined = members.findClubIdsByUserId(userId);
        Set<Long> allied = joined.isEmpty() ? Set.of() : alliances.findPartnerIds(joined);
        return new Standing(joined, allied, kickedMembers.findClubIdsByUserId(userId));
    }
}
