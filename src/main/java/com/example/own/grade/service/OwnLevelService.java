package com.example.own.grade.service;

import com.example.own.attendance.domain.AttendancePolicy;
import com.example.own.grade.repository.AppliedGameRepository;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

/** 평가 기한이 끝난 경기를 OWN 등급에 반영한다. */
@Service
public class OwnLevelService {

    private static final Logger log = LoggerFactory.getLogger(OwnLevelService.class);

    /** 한 번에 처리하는 최대 개수. 넘치면 다음 주기에 이어서 처리한다. */
    static final int BATCH_SIZE = 500;

    private final AppliedGameRepository appliedGames;
    private final OwnLevelApplier applier;

    OwnLevelService(AppliedGameRepository appliedGames, OwnLevelApplier applier) {
        this.appliedGames = appliedGames;
        this.applier = applier;
    }

    /**
     * @param now 서버 시간 (Clock 빈에서 구해 넘긴다)
     * @return 반영한 경기의 수
     */
    public int process(Instant now) {
        int applied = 0;
        for (long postId : appliedGames.findUnappliedPostIds(now.minus(AttendancePolicy.REVIEW_PERIOD),
                PageRequest.of(0, BATCH_SIZE))) {
            try {
                if (applier.apply(postId, now)) {
                    applied++;
                }
            } catch (RuntimeException e) {
                // 한 경기의 실패가 나머지를 막지 않는다. 다음 주기에 다시 시도한다
                log.error("OWN 등급 반영 실패 postId={}", postId, e);
            }
        }
        return applied;
    }
}
