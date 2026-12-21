package com.example.own.user.controller;

import com.example.own.global.security.CurrentUser;
import com.example.own.user.dto.MeResponse;
import com.example.own.user.dto.ProfileImageResponse;
import com.example.own.user.dto.UpdatePreferencesRequest;
import com.example.own.user.dto.UpdateProfileRequest;
import com.example.own.user.dto.UpdateVisibilityRequest;
import com.example.own.user.dto.VisibilityResponse;
import com.example.own.user.service.MeService;
import com.example.own.user.service.PreferencesService;
import com.example.own.user.service.ProfileImageService;
import com.example.own.user.service.ProfileService;
import com.example.own.user.service.VisibilityService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** 내 정보 (contracts/api/02-profile.md). 권한은 모두 '회원'이고, 바꾸는 대상은 항상 토큰의 사용자다. */
@RestController
public class MeController {

    private final MeService meService;
    private final ProfileService profileService;
    private final ProfileImageService profileImageService;
    private final PreferencesService preferencesService;
    private final VisibilityService visibilityService;

    public MeController(MeService meService, ProfileService profileService, ProfileImageService profileImageService,
                        PreferencesService preferencesService, VisibilityService visibilityService) {
        this.meService = meService;
        this.profileService = profileService;
        this.profileImageService = profileImageService;
        this.preferencesService = preferencesService;
        this.visibilityService = visibilityService;
    }

    @GetMapping("/v1/me")
    public MeResponse me(@CurrentUser Long userId) {
        return meService.getMe(userId);
    }

    @PatchMapping("/v1/me/profile")
    public MeResponse updateProfile(@CurrentUser Long userId, @Valid @RequestBody UpdateProfileRequest request) {
        return profileService.updateProfile(userId, request);
    }

    /** 전체를 덮어쓴다 */
    @PutMapping("/v1/me/preferences")
    public MeResponse updatePreferences(@CurrentUser Long userId,
                                        @Valid @RequestBody UpdatePreferencesRequest request) {
        return preferencesService.updatePreferences(userId, request);
    }

    /** 보낸 필드만 바뀐다 */
    @PatchMapping("/v1/me/visibility")
    public VisibilityResponse updateVisibility(@CurrentUser Long userId, @RequestBody UpdateVisibilityRequest request) {
        return visibilityService.updateVisibility(userId, request);
    }

    /** multipart/form-data, 파일 필드 이름은 file */
    @PostMapping("/v1/me/profile-image")
    public ProfileImageResponse updateProfileImage(@CurrentUser Long userId,
                                                   @RequestPart(name = "file", required = false) MultipartFile file) {
        return profileImageService.updateProfileImage(userId, file);
    }
}
