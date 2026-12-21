package com.example.own.follow.controller;

import com.example.own.follow.dto.FollowResponse;
import com.example.own.follow.service.FollowService;
import com.example.own.global.security.CurrentUser;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/** 팔로우 (contracts/api/02-profile.md). 모두 회원만. */
@RestController
public class FollowController {

    private final FollowService followService;

    public FollowController(FollowService followService) {
        this.followService = followService;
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
}
