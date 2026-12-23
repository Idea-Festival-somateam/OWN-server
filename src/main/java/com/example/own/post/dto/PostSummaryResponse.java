package com.example.own.post.dto;

import com.example.own.global.config.ClockConfig;
import com.example.own.post.domain.ClosedReason;
import com.example.own.post.domain.JoinScope;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostConditions;
import com.example.own.post.domain.PostState;
import com.example.own.post.domain.PostStatus;
import com.example.own.user.domain.Region;
import com.example.own.user.domain.Sport;
import com.example.own.user.domain.User;
import java.time.Instant;
import java.time.OffsetDateTime;

/** PostSummary: 목록·카드용 (contracts/api/00-common.md 공통 객체). 시각은 +09:00, status는 서버 시간 기준이다. */
public record PostSummaryResponse(
        long postId,
        String title,
        Sport sport,
        String sportOther,
        Region region,
        String place,
        OffsetDateTime startAt,
        OffsetDateTime endAt,
        OffsetDateTime deadlineAt,
        boolean deadlineCustom,
        int capacity,
        int confirmedCount,
        PostStatus status,
        ClosedReason closedReason,
        PostConditions conditions,
        String thumbnailUrl,
        PostDetailResponse.Author author,
        PostClubResponse club,
        JoinScope joinScope) {

    /** @param thumbnailUrl 첫 번째 사진. 없으면 null */
    public static PostSummaryResponse of(Post post, User author, String thumbnailUrl, PostClubResponse club,
                                         Instant now) {
        PostState state = post.effectiveState(now);
        return new PostSummaryResponse(
                post.getId(),
                post.getTitle(),
                post.getSport(),
                post.getSportOther(),
                post.getRegion(),
                post.getPlace(),
                ClockConfig.toSeoul(post.getStartAt()),
                ClockConfig.toSeoul(post.getEndAt()),
                ClockConfig.toSeoul(post.getDeadlineAt()),
                post.isDeadlineCustom(),
                post.getCapacity(),
                post.getConfirmedCount(),
                state.status(),
                state.closedReason(),
                post.getConditions(),
                thumbnailUrl,
                new PostDetailResponse.Author(author.getId(), author.getNickname(), author.getProfileImageUrl()),
                club,
                post.getJoinScope());
    }
}
