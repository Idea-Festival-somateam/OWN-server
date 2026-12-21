package com.example.own.auth.dto;

import com.example.own.auth.service.LoginTokenIssuer.LoginTokens;
import com.example.own.global.config.ClockConfig;
import java.time.OffsetDateTime;

/** 토큰 재발급의 응답 (contracts/api/01-auth.md). */
public record TokenResponse(
        String accessToken,
        OffsetDateTime accessTokenExpiresAt,
        String refreshToken,
        OffsetDateTime refreshTokenExpiresAt) {

    public static TokenResponse of(LoginTokens tokens) {
        return new TokenResponse(
                tokens.access().value(), ClockConfig.toSeoul(tokens.access().expiresAt()),
                tokens.refresh().value(), ClockConfig.toSeoul(tokens.refresh().expiresAt()));
    }

    /** 토큰이 로그에 찍히지 않게 한다. */
    @Override
    public String toString() {
        return "TokenResponse[]";
    }
}
