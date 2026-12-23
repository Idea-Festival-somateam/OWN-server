package com.example.own.club.service;

import com.example.own.club.repository.ClubMemberRepository;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import org.springframework.stereotype.Component;

/** 클럽장과 운영진만 하는 일의 권한 확인 (PRD v2 BR-43). 요청마다 DB의 지금 역할로 본다. */
@Component
class ClubStaffCheck {

    private final ClubMemberRepository members;

    ClubStaffCheck(ClubMemberRepository members) {
        this.members = members;
    }

    /** @throws BusinessException NOT_CLUB_STAFF: 멤버가 아니거나 일반 멤버 */
    void require(long clubId, long userId) {
        boolean allowed = members.findByClubIdAndUserId(clubId, userId)
                .filter(member -> member.getRole().isStaffOrLeader())
                .isPresent();
        if (!allowed) {
            throw new BusinessException(ErrorCode.NOT_CLUB_STAFF);
        }
    }
}
