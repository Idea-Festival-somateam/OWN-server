package com.example.own.moderation.dto;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * GET /v1/me/moderation (contracts/api/11-moderation.md)
 *
 * @param strikeResetAt 이대로 걸리지 않으면 횟수가 0이 되는 시각. 횟수가 0이면 null
 * @param timeout       지금 걸려 있는 타임아웃. 없으면 null
 */
public record MyModerationResponse(int strikeCount, OffsetDateTime strikeResetAt, Timeout timeout,
                                   List<FlaggedContentResponse> lastFlagged) {

    public record Timeout(long timeoutId, OffsetDateTime startedAt, OffsetDateTime until, List<Long> releasedClubIds,
                          List<ReleaseRequestResponse> releaseRequests) {
    }
}
