package com.example.own.moderation.service;

import com.example.own.global.config.ClockConfig;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.global.error.ErrorResponse;
import com.example.own.moderation.domain.ModerationStrike;
import com.example.own.moderation.domain.ReleaseRequestStatus;
import com.example.own.moderation.repository.ModerationStrikeRepository;
import com.example.own.moderation.repository.TimeoutReleaseRequestRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.springframework.stereotype.Component;

/** 지금 댓글과 채팅이 막혀 있는지 (PRD v2 BR-80, BR-82). 다른 도메인은 이 클래스로만 확인한다. */
@Component
public class Timeouts {

    private final ModerationStrikeRepository strikes;
    private final TimeoutReleaseRequestRepository releaseRequests;
    private final Clock clock;

    Timeouts(ModerationStrikeRepository strikes, TimeoutReleaseRequestRepository releaseRequests, Clock clock) {
        this.strikes = strikes;
        this.releaseRequests = releaseRequests;
        this.clock = clock;
    }

    /**
     * @param clubId 클럽 채팅방, 클럽 모집글의 방과 댓글이면 그 클럽. 클럽장이 풀어 줬는지 본다.
     *               개인 모집글, 연합 방, 1:1 방이면 null
     * @return 막힌 것이 끝나는 시각. 쓸 수 있으면 null
     */
    public OffsetDateTime blockedUntil(long userId, Long clubId) {
        Instant now = clock.instant();
        return strikes.findFirstByUserIdOrderByIdDesc(userId)
                .filter(strike -> strike.isTimeoutActive(now))
                .filter(strike -> clubId == null || !releaseRequests.existsByStrikeIdAndClubIdAndStatus(
                        strike.getId(), clubId, ReleaseRequestStatus.RELEASED))
                .map(ModerationStrike::getTimeoutUntil)
                .map(ClockConfig::toSeoul)
                .orElse(null);
    }

    /** @throws BusinessException USER_TIMED_OUT: 막혀 있음. details에 끝나는 시각이 있다 */
    public void requireNotBlocked(long userId, Long clubId) {
        OffsetDateTime until = blockedUntil(userId, clubId);
        if (until != null) {
            throw new BusinessException(ErrorCode.USER_TIMED_OUT, List.of(new ErrorResponse.Detail("timeoutUntil",
                    DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(until))));
        }
    }
}
