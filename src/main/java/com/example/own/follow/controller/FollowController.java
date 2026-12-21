package com.example.own.follow.controller;

import com.example.own.follow.dto.FollowResponse;
import com.example.own.follow.dto.FollowUserResponse;
import com.example.own.follow.service.FollowListService;
import com.example.own.follow.service.FollowService;
import com.example.own.global.paging.CursorResponse;
import com.example.own.global.paging.IdCursor;
import com.example.own.global.security.CurrentUser;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 팔로우, 팔로워·팔로잉 목록 (contracts/api/02-profile.md). 모두 회원만. */
@RestController
public class FollowController {

    private final FollowService followService;
    private final FollowListService followListService;

    public FollowController(FollowService followService, FollowListService followListService) {
        this.followService = followService;
        this.followListService = followListService;
    }

    /** 이미 팔로우 중이어도 200과 같은 결과 */
    @PostMapping("/v1/users/{userId}/follow")
    public FollowResponse follow(@CurrentUser Long userId, @PathVariable("userId") long targetId) {
        return followService.follow(userId, targetId);
    }

    /** 팔로우하지 않은 상대여도 200과 같은 결과 */
    @DeleteMapping("/v1/users/{userId}/follow")
    public FollowResponse unfollow(@CurrentUser Long userId, @PathVariable("userId") long targetId) {
        return followService.unfollow(userId, targetId);
    }

    /** 최근에 팔로우한 순. 나와 차단 관계인 사람은 빠진다 */
    @GetMapping("/v1/users/{userId}/followers")
    public CursorResponse<FollowUserResponse> followers(
            @CurrentUser Long viewerId,
            @PathVariable("userId") long targetId,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "" + IdCursor.DEFAULT_SIZE) @Min(1) @Max(IdCursor.MAX_SIZE) int size) {
        return followListService.followers(viewerId, targetId, cursor, size);
    }

    /** 최근에 팔로우한 순. 나와 차단 관계인 사람은 빠진다 */
    @GetMapping("/v1/users/{userId}/followings")
    public CursorResponse<FollowUserResponse> followings(
            @CurrentUser Long viewerId,
            @PathVariable("userId") long targetId,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "" + IdCursor.DEFAULT_SIZE) @Min(1) @Max(IdCursor.MAX_SIZE) int size) {
        return followListService.followings(viewerId, targetId, cursor, size);
    }
}
