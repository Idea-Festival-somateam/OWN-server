package com.example.own.internal.dto;

import com.example.own.user.domain.User;

/**
 * 내부 API의 사용자 요약 (contracts/api/07-server-to-server.md의 POST /internal/v1/users/summaries).
 *
 * @param withdrawn 탈퇴한 사용자인지. 탈퇴(user.withdrawn)는 MVP 이후라 지금은 항상 false다
 */
public record UserSummaryResponse(long userId, String nickname, String profileImageUrl, boolean withdrawn) {

    public static UserSummaryResponse from(User user) {
        return new UserSummaryResponse(user.getId(), user.getNickname(), user.getProfileImageUrl(), false);
    }
}
