package com.example.own.auth.dto;

import com.example.own.auth.service.LoginTokenIssuer.LoginTokens;
import com.example.own.global.config.ClockConfig;
import com.example.own.user.domain.User;
import java.time.OffsetDateTime;

/** 회원가입과 로그인의 응답 (contracts/api/01-auth.md). */
public record LoginResponse(
        String accessToken,
        OffsetDateTime accessTokenExpiresAt,
        String refreshToken,
        OffsetDateTime refreshTokenExpiresAt,
        LoginUser user) {

    /** @param onboardingCompleted 관심 종목과 활동 지역을 설정했는지 */
    public record LoginUser(long userId, String nickname, String profileImageUrl, boolean onboardingCompleted) {
    }

    public static LoginResponse of(LoginTokens tokens, User user, boolean onboardingCompleted) {
        return new LoginResponse(
                tokens.access().value(), ClockConfig.toSeoul(tokens.access().expiresAt()),
                tokens.refresh().value(), ClockConfig.toSeoul(tokens.refresh().expiresAt()),
                new LoginUser(user.getId(), user.getNickname(), user.getProfileImageUrl(), onboardingCompleted));
    }

    /** 토큰이 로그에 찍히지 않게 한다. */
    @Override
    public String toString() {
        return "LoginResponse[userId=" + user.userId() + "]";
    }
}
