package com.example.own.auth.service;

import com.example.own.auth.repository.RefreshTokenStore;
import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.global.security.jwt.JwtTokenProvider.IssuedToken;
import java.time.Clock;
import org.springframework.stereotype.Component;

/** 로그인할 때마다 새 묶음으로 Access·Refresh 토큰을 만들고 Refresh 토큰을 기록한다 (docs/contracts/jwt.md). */
@Component
public class LoginTokenIssuer {

    private final JwtTokenProvider tokenProvider;
    private final RefreshTokenStore refreshTokenStore;
    private final Clock clock;

    public LoginTokenIssuer(JwtTokenProvider tokenProvider, RefreshTokenStore refreshTokenStore, Clock clock) {
        this.tokenProvider = tokenProvider;
        this.refreshTokenStore = refreshTokenStore;
        this.clock = clock;
    }

    public LoginTokens issue(long userId) {
        String familyId = JwtTokenProvider.newFamilyId();
        IssuedToken access = tokenProvider.issueAccess(userId);
        IssuedToken refresh = tokenProvider.issueRefresh(userId, familyId);
        refreshTokenStore.saveNewFamily(userId, refresh.jti(), familyId, clock.instant(), refresh.expiresAt());
        return new LoginTokens(access, refresh);
    }

    public record LoginTokens(IssuedToken access, IssuedToken refresh) {
    }
}
