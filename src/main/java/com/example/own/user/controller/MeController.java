package com.example.own.user.controller;

import com.example.own.global.security.CurrentUser;
import com.example.own.user.dto.MeResponse;
import com.example.own.user.dto.UpdateProfileRequest;
import com.example.own.user.service.MeService;
import com.example.own.user.service.ProfileService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** 내 정보 (contracts/api/02-profile.md). 권한은 모두 '회원'이고, 바꾸는 대상은 항상 토큰의 사용자다. */
@RestController
public class MeController {

    private final MeService meService;
    private final ProfileService profileService;

    public MeController(MeService meService, ProfileService profileService) {
        this.meService = meService;
        this.profileService = profileService;
    }

    @GetMapping("/v1/me")
    public MeResponse me(@CurrentUser Long userId) {
        return meService.getMe(userId);
    }

    @PatchMapping("/v1/me/profile")
    public MeResponse updateProfile(@CurrentUser Long userId, @Valid @RequestBody UpdateProfileRequest request) {
        return profileService.updateProfile(userId, request);
    }
}
