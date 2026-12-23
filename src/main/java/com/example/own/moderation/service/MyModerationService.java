package com.example.own.moderation.service;

import com.example.own.global.config.ClockConfig;
import com.example.own.moderation.domain.ModerationStrike;
import com.example.own.moderation.domain.ReleaseRequestStatus;
import com.example.own.moderation.domain.TimeoutReleaseRequest;
import com.example.own.moderation.dto.FlaggedContentResponse;
import com.example.own.moderation.dto.MyModerationResponse;
import com.example.own.moderation.dto.ReleaseRequestResponse;
import com.example.own.moderation.repository.ModerationStrikeRepository;
import com.example.own.moderation.repository.TimeoutReleaseRequestRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 내 걸린 횟수, 타임아웃, 해제 요청 (contracts/api/11-moderation.md GET /v1/me/moderation) */
@Service
public class MyModerationService {

    private final ModerationStrikeRepository strikes;
    private final TimeoutReleaseRequestRepository releaseRequests;
    private final FlaggedContents contents;
    private final Clock clock;

    MyModerationService(ModerationStrikeRepository strikes, TimeoutReleaseRequestRepository releaseRequests,
                        FlaggedContents contents, Clock clock) {
        this.strikes = strikes;
        this.releaseRequests = releaseRequests;
        this.contents = contents;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public MyModerationResponse get(long userId) {
        ModerationStrike last = strikes.findFirstByUserIdOrderByIdDesc(userId).orElse(null);
        if (last == null) {
            return new MyModerationResponse(0, null, null, List.of());
        }
        Instant now = clock.instant();
        int count = last.countAt(now);
        List<FlaggedContentResponse> lastFlagged = contents.of(last.getId(), now);
        return new MyModerationResponse(count, count == 0 ? null : ClockConfig.toSeoul(last.resetAt()),
                last.isTimeoutActive(now) ? timeout(last, now) : null, lastFlagged);
    }

    private MyModerationResponse.Timeout timeout(ModerationStrike strike, Instant now) {
        List<TimeoutReleaseRequest> requests = releaseRequests.findByStrikeIdOrderById(strike.getId());
        return new MyModerationResponse.Timeout(strike.getId(), ClockConfig.toSeoul(strike.getFlaggedAt()),
                ClockConfig.toSeoul(strike.getTimeoutUntil()),
                requests.stream().filter(request -> request.getStatus() == ReleaseRequestStatus.RELEASED)
                        .map(TimeoutReleaseRequest::getClubId).toList(),
                requests.stream().map(request -> ReleaseRequestResponse.of(request, now)).toList());
    }
}
