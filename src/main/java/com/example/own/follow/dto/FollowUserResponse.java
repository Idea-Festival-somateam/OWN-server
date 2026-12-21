package com.example.own.follow.dto;

import com.example.own.user.domain.User;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * 팔로워·팔로잉 목록의 한 사람 (contracts/api/02-profile.md의 GET /v1/users/{userId}/followers·followings).
 *
 * @param isFollowing 보는 사람(토큰의 회원)이 이 사람을 팔로우 중인지
 */
public record FollowUserResponse(
        long userId,
        String nickname,
        String profileImageUrl,
        @JsonProperty("isFollowing") boolean isFollowing) {

    public static FollowUserResponse of(User user, boolean isFollowing) {
        return new FollowUserResponse(user.getId(), user.getNickname(), user.getProfileImageUrl(), isFollowing);
    }
}
