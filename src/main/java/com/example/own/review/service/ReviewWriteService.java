package com.example.own.review.service;

import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.global.error.ErrorResponse.Detail;
import com.example.own.moderation.domain.ModerationCategory;
import com.example.own.moderation.service.ContentModerator;
import com.example.own.moderation.service.StrikeRecorder;
import com.example.own.review.dto.ReviewRequest;
import com.example.own.review.dto.ReviewTargetResponse;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * 평가 저장. 새로 쓰거나 고친 댓글은 저장하기 전에 AI가 검사한다 (PRD v2 BR-74, BR-76, BR-78).
 * 트랜잭션을 열지 않는다: AI를 기다리는 동안 모집글 행을 잠그지 않고, 걸린 횟수가 저장 실패와 함께 되돌려지지 않게 한다.
 */
@Service
public class ReviewWriteService {

    private final ReviewService reviews;
    private final ContentModerator moderator;
    private final StrikeRecorder strikes;
    private final Clock clock;

    ReviewWriteService(ReviewService reviews, ContentModerator moderator, StrikeRecorder strikes, Clock clock) {
        this.clock = clock;
        this.reviews = reviews;
        this.moderator = moderator;
        this.strikes = strikes;
    }

    /**
     * @throws BusinessException CONTENT_FLAGGED: 댓글이 걸림. 저장하지 않고 횟수에 넣는다.
     *                           MODERATION_UNAVAILABLE: AI가 답하지 않음. 저장하지 않고 횟수에도 넣지 않는다
     */
    public ReviewTargetResponse write(long postId, long userId, long targetId, ReviewRequest request) {
        Instant requestedAt = clock.instant();
        if (reviews.needsInspection(postId, userId, targetId, request)) {
            inspect(userId, request.comment(), requestedAt);
        }
        // 검사하는 동안 기한이 지나거나 타임아웃을 받았을 수 있어서, 저장할 때 규칙을 다시 본다
        return reviews.write(postId, userId, targetId, request);
    }

    private void inspect(long userId, String comment, Instant requestedAt) {
        List<ModerationCategory> found = moderator.inspect(List.of(comment)).getFirst();
        if (!found.isEmpty()) {
            strikes.recordComment(userId, comment, requestedAt, found);
            throw new BusinessException(ErrorCode.CONTENT_FLAGGED,
                    found.stream().map(category -> new Detail("comment", category.name())).toList());
        }
    }
}
