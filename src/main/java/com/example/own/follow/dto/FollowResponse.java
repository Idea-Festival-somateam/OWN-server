package com.example.own.follow.dto;

/** 팔로우·팔로우 취소 응답 (contracts/api/02-profile.md). followerCount는 상대의 팔로워 수다. */
public record FollowResponse(long userId, boolean following, long followerCount) {
}
