package com.example.own.auth.service;

import com.example.own.auth.repository.RefreshTokenStore;
import com.example.own.global.error.BusinessException;
import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.global.security.jwt.JwtTokenProvider.RefreshTokenClaims;
import org.springframework.stereotype.Service;

/**
 * 로그아웃 (PRD FR-AUTH-04, docs/contracts/jwt.md '로그아웃'). 그 기기의 묶음만 폐기하고 다른 기기는 그대로 둔다.
 * 이미 발급한 Access 토큰은 만료(최대 30분)까지 유효하다.
 */
@Service
public class LogoutService {

    private final JwtTokenProvider tokenProvider;
    private final RefreshTokenStore refreshTokenStore;

    public LogoutService(JwtTokenProvider tokenProvider, RefreshTokenStore refreshTokenStore) {
        this.tokenProvider = tokenProvider;
        this.refreshTokenStore = refreshTokenStore;
    }

    /** @param userId Access 토큰의 사용자. 다른 사람의 Refresh 토큰이면 폐기하지 않는다 */
    public void logout(long userId, String refreshToken) {
        RefreshTokenClaims claims;
        try {
            claims = tokenProvider.parseRefresh(refreshToken);
        } catch (BusinessException e) {
            // 잘못됐거나 만료된 토큰은 이미 쓸 수 없으므로 할 일이 없다
            return;
        }
        if (claims.userId() == userId) {
            refreshTokenStore.revokeFamily(userId, claims.familyId());
        }
    }
}
