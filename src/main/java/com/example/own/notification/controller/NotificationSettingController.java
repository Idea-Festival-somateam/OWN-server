package com.example.own.notification.controller;

import com.example.own.global.security.CurrentUser;
import com.example.own.notification.dto.NotificationSettingsRequest;
import com.example.own.notification.dto.NotificationSettingsResponse;
import com.example.own.notification.service.NotificationSettingService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** 알림 설정 조회·변경 (contracts/api/05-mypage-notification.md). 회원만, 본인 설정만. */
@RestController
public class NotificationSettingController {

    private final NotificationSettingService settingService;

    public NotificationSettingController(NotificationSettingService settingService) {
        this.settingService = settingService;
    }

    @GetMapping("/v1/me/notification-settings")
    public NotificationSettingsResponse get(@CurrentUser Long userId) {
        return settingService.get(userId);
    }

    @PutMapping("/v1/me/notification-settings")
    public NotificationSettingsResponse update(@CurrentUser Long userId,
                                               @Valid @RequestBody NotificationSettingsRequest request) {
        return settingService.update(userId, request);
    }
}
