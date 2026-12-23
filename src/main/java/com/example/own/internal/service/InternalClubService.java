package com.example.own.internal.service;

import com.example.own.club.domain.ClubRole;
import com.example.own.club.repository.ClubMemberRepository;
import com.example.own.club.repository.ClubRepository;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.internal.dto.ClubChatMembershipResponse;
import com.example.own.internal.dto.InternalClubSummaryResponse;
import com.example.own.moderation.service.Timeouts;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Nest가 클럽 채팅방 입장·재연결·메시지 전송과 채팅방 목록에 쓰는 클럽 정보 (PRD v2 BR-49). 항상 DB의 최신 값으로 만든다. */
@Service
public class InternalClubService {

    private final ClubRepository clubs;
    private final ClubMemberRepository members;
    private final Timeouts timeouts;

    InternalClubService(ClubRepository clubs, ClubMemberRepository members, Timeouts timeouts) {
        this.timeouts = timeouts;
        this.clubs = clubs;
        this.members = members;
    }

    /** @throws BusinessException CLUB_NOT_FOUND: 없거나 해체된 클럽. Nest는 닫힌 방으로 본다 */
    @Transactional(readOnly = true)
    public ClubChatMembershipResponse chatMembership(long clubId, long userId) {
        if (!clubs.existsById(clubId)) {
            throw new BusinessException(ErrorCode.CLUB_NOT_FOUND);
        }
        return members.findByClubIdAndUserId(clubId, userId)
                .map(member -> new ClubChatMembershipResponse(clubId, true, member.getRole().name(),
                        timeouts.blockedUntil(userId, clubId)))
                .orElseGet(() -> new ClubChatMembershipResponse(clubId, false, ClubRole.NOT_A_MEMBER, null));
    }

    /** @throws BusinessException CLUB_NOT_FOUND: 없거나 해체된 클럽 */
    @Transactional(readOnly = true)
    public InternalClubSummaryResponse summary(long clubId) {
        return clubs.findById(clubId)
                .map(club -> new InternalClubSummaryResponse(club.getId(), club.getName(), club.getImageUrl()))
                .orElseThrow(() -> new BusinessException(ErrorCode.CLUB_NOT_FOUND));
    }
}
