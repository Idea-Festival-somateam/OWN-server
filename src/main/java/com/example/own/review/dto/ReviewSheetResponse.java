package com.example.own.review.dto;

import com.example.own.user.domain.Sport;
import java.time.OffsetDateTime;
import java.util.List;

/** GET /v1/posts/{postId}/reviews */
public record ReviewSheetResponse(
        long postId,
        Sport sport,
        String sportOther,
        OffsetDateTime openedAt,
        OffsetDateTime deadlineAt,
        boolean open,
        Long mvpVoteUserId,
        List<ReviewTargetResponse> targets) {
}
