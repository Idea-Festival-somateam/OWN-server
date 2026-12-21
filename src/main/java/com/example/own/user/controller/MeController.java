package com.example.own.user.controller;

import com.example.own.global.security.CurrentUser;
import com.example.own.user.dto.MeResponse;
import com.example.own.user.service.MeService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** 내 정보 (contracts/api/02-profile.md). 권한은 '회원'이다. */
@RestController
public class MeController {

    private final MeService meService;

    public MeController(MeService meService) {
        this.meService = meService;
    }

    @GetMapping("/v1/me")
    public MeResponse me(@CurrentUser Long userId) {
        return meService.getMe(userId);
    }
}
