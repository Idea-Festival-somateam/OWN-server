package com.example.own.user.controller;

import com.example.own.global.security.CurrentUser;
import com.example.own.user.dto.UserPublicResponse;
import com.example.own.user.service.UserProfileService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** 다른 사람 프로필 (contracts/api/02-profile.md). */
@RestController
public class UserController {

    private final UserProfileService userProfileService;

    public UserController(UserProfileService userProfileService) {
        this.userProfileService = userProfileService;
    }

    /** 공개. 로그인하지 않았으면 viewerId가 null이고 isFollowing은 false다. */
    @GetMapping("/v1/users/{userId}")
    public UserPublicResponse profile(@PathVariable long userId, @CurrentUser(required = false) Long viewerId) {
        return userProfileService.getPublicProfile(userId, viewerId);
    }
}
