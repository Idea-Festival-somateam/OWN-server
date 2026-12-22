package com.example.own.mypage.dto;

import com.example.own.global.config.ClockConfig;
import com.example.own.mypage.domain.Activity;
import com.example.own.mypage.domain.ActivityType;
import com.example.own.post.domain.Post;
import java.time.OffsetDateTime;

/** 활동 내역 한 건 (contracts/api/05-mypage-notification.md의 GET /v1/me/activities). */
public record ActivityResponse(long activityId, ActivityType type, PostInfo post, OffsetDateTime occurredAt) {

    public record PostInfo(long postId, String title, OffsetDateTime startAt) {
    }

    public static ActivityResponse of(Activity activity, Post post) {
        return new ActivityResponse(activity.getId(), activity.getType(),
                new PostInfo(post.getId(), post.getTitle(), ClockConfig.toSeoul(post.getStartAt())),
                ClockConfig.toSeoul(activity.getOccurredAt()));
    }
}
