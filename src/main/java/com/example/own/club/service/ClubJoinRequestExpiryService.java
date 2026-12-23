package com.example.own.club.service;

import com.example.own.club.domain.ClubJoinRequest;
import com.example.own.club.repository.ClubJoinRequestRepository;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

/** 7일 동안 처리되지 않은 가입 신청을 찾아 만료시킨다 (PRD v2 BR-38). */
@Service
public class ClubJoinRequestExpiryService {

    private static final Logger log = LoggerFactory.getLogger(ClubJoinRequestExpiryService.class);

    /** 한 번에 처리하는 최대 개수. 넘치면 다음 주기에 이어서 처리한다. */
    static final int BATCH_SIZE = 500;

    private final ClubJoinRequestRepository joinRequests;
    private final ClubJoinRequestExpiry expiry;

    ClubJoinRequestExpiryService(ClubJoinRequestRepository joinRequests, ClubJoinRequestExpiry expiry) {
        this.joinRequests = joinRequests;
        this.expiry = expiry;
    }

    /**
     * @param now 서버 시간 (Clock 빈에서 구해 넘긴다)
     * @return 만료로 바뀐 신청의 수
     */
    public int process(Instant now) {
        int expired = 0;
        for (ClubJoinRequest request : joinRequests.findOverdue(now, PageRequest.of(0, BATCH_SIZE))) {
            try {
                if (expiry.expire(request.getClubId(), request.getId(), now)) {
                    expired++;
                }
            } catch (RuntimeException e) {
                // 한 신청의 실패가 나머지를 막지 않는다. 다음 주기에 다시 시도한다
                log.error("클럽 가입 신청 만료 실패 requestId={}", request.getId(), e);
            }
        }
        return expired;
    }
}
