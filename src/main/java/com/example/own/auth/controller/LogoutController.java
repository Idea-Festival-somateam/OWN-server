package com.example.own.auth.controller;

import com.example.own.auth.dto.RefreshTokenRequest;
import com.example.own.auth.service.LogoutService;
import com.example.own.global.security.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 로그아웃 (contracts/api/01-auth.md). */
@RestController
public class LogoutController {

    private final LogoutService service;

    public LogoutController(LogoutService service) {
        this.service = service;
    }

    /** 토큰이 비어 있어도 계약대로 204를 주려고 @Valid를 붙이지 않는다. */
    @PostMapping("/v1/auth/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@CurrentUser Long userId, @RequestBody RefreshTokenRequest request) {
        service.logout(userId, request.refreshToken());
    }
}
