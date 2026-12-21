package com.example.own.auth.controller;

import com.example.own.auth.dto.RefreshTokenRequest;
import com.example.own.auth.dto.TokenResponse;
import com.example.own.auth.service.TokenReissueService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** 토큰 재발급 (contracts/api/01-auth.md). */
@RestController
public class TokenReissueController {

    private final TokenReissueService service;

    public TokenReissueController(TokenReissueService service) {
        this.service = service;
    }

    @PostMapping("/v1/auth/reissue")
    public TokenResponse reissue(@Valid @RequestBody RefreshTokenRequest request) {
        return service.reissue(request.refreshToken());
    }
}
