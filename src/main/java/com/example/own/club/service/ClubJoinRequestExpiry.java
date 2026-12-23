package com.example.own.club.service;

import com.example.own.club.repository.ClubJoinRequestRepository;
import com.example.own.club.repository.ClubRepository;
import java.time.Instant;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 가입 신청 한 개를 만료시킨다. 신청마다 따로 트랜잭션을 열어서 하나가 실패해도 나머지는 처리된다.
 * 승인·취소와 겹치지 않게 클럽 행을 잠그고 상태를 다시 확인한다.
 */
@Component
class ClubJoinRequestExpiry {

    private final ClubRepository clubs;
    private final ClubJoinRequestRepository joinRequests;

    ClubJoinRequestExpiry(ClubRepository clubs, ClubJoinRequestRepository joinRequests) {
        this.clubs = clubs;
        this.joinRequests = joinRequests;
    }

    /** @return 만료로 바꿨으면 true. 그 사이에 처리됐거나 클럽이 없어졌으면 false */
    @Transactional
    public boolean expire(long clubId, long requestId, Instant now) {
        if (clubs.findByIdForUpdate(clubId).isEmpty()) {
            return false;
        }
        return joinRequests.findByIdAndClubId(requestId, clubId)
                .filter(request -> request.isOverdue(now))
                .map(request -> {
                    request.expire();
                    return true;
                })
                .orElse(false);
    }
}
