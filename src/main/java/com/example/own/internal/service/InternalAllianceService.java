package com.example.own.internal.service;

import com.example.own.club.domain.ClubAlliance;
import com.example.own.club.repository.ClubAllianceRepository;
import com.example.own.club.repository.ClubMemberRepository;
import com.example.own.club.repository.ClubRepository;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.internal.dto.AllianceChatMembershipResponse;
import com.example.own.internal.dto.InternalAllianceSummaryResponse;
import com.example.own.internal.dto.InternalClubSummaryResponse;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Nest가 연합 채팅방 입장·메시지 전송과 채팅방 목록에 쓰는 연합 정보 (PRD v2 BR-52). 항상 DB의 최신 값으로 만든다. */
@Service
public class InternalAllianceService {

    private final ClubAllianceRepository alliances;
    private final ClubMemberRepository members;
    private final ClubRepository clubs;

    InternalAllianceService(ClubAllianceRepository alliances, ClubMemberRepository members, ClubRepository clubs) {
        this.alliances = alliances;
        this.members = members;
        this.clubs = clubs;
    }

    /** @throws BusinessException ALLIANCE_NOT_FOUND: 없거나 풀린 연합. Nest는 닫힌 방으로 본다 */
    @Transactional(readOnly = true)
    public AllianceChatMembershipResponse chatMembership(long allianceId, long userId) {
        ClubAlliance alliance = find(allianceId);
        boolean member = Stream.of(alliance.getClubAId(), alliance.getClubBId())
                .map(clubId -> members.findByClubIdAndUserId(clubId, userId))
                .flatMap(Optional::stream)
                .anyMatch(found -> found.getRole().isStaffOrLeader());
        return new AllianceChatMembershipResponse(allianceId, member);
    }

    /** @throws BusinessException ALLIANCE_NOT_FOUND: 없거나 풀린 연합 */
    @Transactional(readOnly = true)
    public InternalAllianceSummaryResponse summary(long allianceId) {
        ClubAlliance alliance = find(allianceId);
        List<InternalClubSummaryResponse> both = Stream.of(alliance.getClubAId(), alliance.getClubBId())
                .map(clubs::findById)
                .flatMap(Optional::stream)
                .map(club -> new InternalClubSummaryResponse(club.getId(), club.getName(), club.getImageUrl()))
                .toList();
        return new InternalAllianceSummaryResponse(allianceId, both);
    }

    private ClubAlliance find(long allianceId) {
        return alliances.findById(allianceId)
                .orElseThrow(() -> new BusinessException(ErrorCode.ALLIANCE_NOT_FOUND));
    }
}
