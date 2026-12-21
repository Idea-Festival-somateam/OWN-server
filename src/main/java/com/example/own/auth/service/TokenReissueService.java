package com.example.own.auth.service;

import com.example.own.auth.dto.TokenResponse;
import com.example.own.auth.repository.RefreshTokenStore;
import com.example.own.auth.repository.RefreshTokenStore.RotateResult;
import com.example.own.auth.service.LoginTokenIssuer.LoginTokens;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.global.security.jwt.JwtTokenProvider.IssuedToken;
import com.example.own.global.security.jwt.JwtTokenProvider.RefreshTokenClaims;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** Refresh 토큰으로 새 토큰을 받는다. 규칙은 docs/contracts/jwt.md '재발급' 표와 같다. */
@Service
public class TokenReissueService {

    private static final Logger log = LoggerFactory.getLogger(TokenReissueService.class);

    private final JwtTokenProvider tokenProvider;
    private final RefreshTokenStore refreshTokenStore;
    private final Clock clock;

    public TokenReissueService(JwtTokenProvider tokenProvider, RefreshTokenStore refreshTokenStore, Clock clock) {
        this.tokenProvider = tokenProvider;
        this.refreshTokenStore = refreshTokenStore;
        this.clock = clock;
    }

    public TokenResponse reissue(String refreshToken) {
        RefreshTokenClaims used = tokenProvider.parseRefresh(refreshToken);

        IssuedToken access = tokenProvider.issueAccess(used.userId());
        IssuedToken refresh = tokenProvider.issueRefresh(used.userId(), used.familyId());
        RotateResult result = refreshTokenStore.rotate(used.userId(), used.familyId(), used.jti(), refresh.jti(),
                clock.instant(), refresh.expiresAt());
        if (result == RotateResult.REUSED) {
            log.warn("이미 쓴 Refresh 토큰이 다시 와서 사용자 {}의 Refresh 토큰을 모두 폐기했다", used.userId());
        }
        if (result != RotateResult.ROTATED) {
            throw new BusinessException(ErrorCode.REFRESH_TOKEN_INVALID);
        }
        return TokenResponse.of(new LoginTokens(access, refresh));
    }
}
