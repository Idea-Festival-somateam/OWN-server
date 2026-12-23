package com.example.own.club.service;

import com.example.own.club.domain.Club;
import com.example.own.club.domain.ClubMember;
import com.example.own.club.domain.ClubRole;
import com.example.own.club.repository.ClubMemberRepository;
import com.example.own.club.repository.ClubRepository;
import com.example.own.event.EventPayload;
import com.example.own.event.EventPayload.LeaveReason;
import com.example.own.event.EventPublisher;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.moderation.repository.TimeoutReleaseRequestRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 클럽 나가기 (PRD v2 BR-45). 스스로 나간 사람은 다시 가입할 수 있다. */
@Service
public class ClubLeaveService {

    private final ClubRepository clubs;
    private final ClubMemberRepository members;
    private final EventPublisher events;
    private final ClubAllianceSync allianceSync;
    private final TimeoutReleaseRequestRepository releaseRequests;

    ClubLeaveService(ClubRepository clubs, ClubMemberRepository members, EventPublisher events,
                     ClubAllianceSync allianceSync, TimeoutReleaseRequestRepository releaseRequests) {
        this.releaseRequests = releaseRequests;
        this.allianceSync = allianceSync;
        this.clubs = clubs;
        this.members = members;
        this.events = events;
    }

    /** @param userId 인증 토큰에서 꺼낸 사용자 ID */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void leave(long clubId, long userId) {
        Club club = clubs.findByIdForUpdate(clubId)
                .orElseThrow(() -> new BusinessException(ErrorCode.CLUB_NOT_FOUND));
        ClubMember member = members.findByClubIdAndUserId(clubId, userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_CLUB_MEMBER));
        // 클럽장은 넘긴 뒤에만 나갈 수 있고, 혼자 남았으면 해체해야 한다
        if (member.getRole() == ClubRole.LEADER) {
            throw new BusinessException(ErrorCode.CLUB_LEADER_CANNOT_LEAVE);
        }
        members.delete(member);
        club.removeMember();
        releaseRequests.expireOfMember(clubId, userId);
        // 커밋된 뒤에만 나간다. Nest가 받아서 클럽 채팅방에서 뺀다 (BR-49).
        events.publish(new EventPayload.ClubLeft(clubId, userId, LeaveReason.LEFT));
        allianceSync.roleChanged(clubId, userId, member.getRole(), null);
    }
}
