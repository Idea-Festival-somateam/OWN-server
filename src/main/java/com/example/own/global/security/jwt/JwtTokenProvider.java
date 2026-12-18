package com.example.own.global.security.jwt;

import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Component;

/**
 * Access·Refresh 토큰을 만들고, 재발급·로그아웃 때 Refresh 토큰을 읽는다 (docs/contracts/jwt.md).
 * Refresh 토큰의 회전·재사용 감지(Redis 기록)는 재발급 기능에서 만든다. 여기는 토큰 자체만 다룬다.
 * 토큰 문자열은 로그에 남기지 않는다.
 */
@Component
public class JwtTokenProvider {

    public static final Duration ACCESS_TTL = Duration.ofMinutes(30);
    public static final Duration REFRESH_TTL = Duration.ofDays(14);

    private final JwtEncoder encoder;
    private final NimbusJwtDecoder refreshDecoder;
    private final JwtKeys keys;
    private final Clock clock;

    public JwtTokenProvider(JwtEncoder encoder, JwtKeys keys, Clock clock) {
        this.encoder = encoder;
        this.keys = keys;
        this.clock = clock;
        this.refreshDecoder = OwnJwt.decoder(keys, clock, OwnJwt.REFRESH);
    }

    public IssuedToken issueAccess(long userId) {
        return issue(userId, OwnJwt.ACCESS, ACCESS_TTL, null);
    }

    /** @param familyId 로그인할 때 새로 만들고, 재발급으로 이어지는 토큰은 같은 값을 넘긴다 ({@link #newFamilyId()}) */
    public IssuedToken issueRefresh(long userId, String familyId) {
        if (familyId == null || familyId.isBlank()) {
            throw new IllegalArgumentException("familyId가 필요하다");
        }
        return issue(userId, OwnJwt.REFRESH, REFRESH_TTL, familyId);
    }

    public static String newFamilyId() {
        return UUID.randomUUID().toString();
    }

    /**
     * Refresh 토큰을 검증하고 내용을 꺼낸다. 서버 기록(사용 여부, 폐기 여부)은 확인하지 않는다.
     *
     * @throws BusinessException 서명이 맞고 만료만 됐으면 REFRESH_TOKEN_EXPIRED, 그 밖의 모든 실패는 REFRESH_TOKEN_INVALID
     */
    public RefreshTokenClaims parseRefresh(String token) {
        if (token == null || token.isBlank()) {
            throw new BusinessException(ErrorCode.REFRESH_TOKEN_INVALID);
        }
        Jwt jwt;
        try {
            jwt = refreshDecoder.decode(token);
        } catch (JwtException e) {
            throw new BusinessException(OwnJwt.isOnlyExpired(e)
                    ? ErrorCode.REFRESH_TOKEN_EXPIRED
                    : ErrorCode.REFRESH_TOKEN_INVALID);
        } catch (RuntimeException e) {
            // 디코더가 감싸지 않은 예외도 앱에는 잘못된 토큰으로 알린다 (500으로 내보내지 않는다)
            throw new BusinessException(ErrorCode.REFRESH_TOKEN_INVALID);
        }
        return new RefreshTokenClaims(
                Long.parseLong(jwt.getSubject()),
                jwt.getId(),
                jwt.getClaimAsString(OwnJwt.FAMILY),
                jwt.getIssuedAt(),
                jwt.getExpiresAt());
    }

    private IssuedToken issue(long userId, String tokenUse, Duration ttl, String familyId) {
        if (userId <= 0) {
            throw new IllegalArgumentException("userId는 양수다");
        }
        // JWT의 iat·exp는 초 단위라 처음부터 초로 자른다. 응답의 만료 시각과 토큰의 exp가 같아진다.
        Instant now = clock.instant().truncatedTo(ChronoUnit.SECONDS);
        Instant expiresAt = now.plus(ttl);
        String jti = UUID.randomUUID().toString();

        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer(OwnJwt.ISSUER)
                .audience(List.of(OwnJwt.AUDIENCE))
                .subject(String.valueOf(userId))
                .claim(OwnJwt.TOKEN_USE, tokenUse)
                .id(jti)
                .issuedAt(now)
                .expiresAt(expiresAt);
        if (familyId != null) {
            claims.claim(OwnJwt.FAMILY, familyId);
        }
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).type("JWT").keyId(keys.keyId()).build();

        String value = encoder.encode(JwtEncoderParameters.from(header, claims.build())).getTokenValue();
        return new IssuedToken(value, jti, expiresAt);
    }

    /** 만든 토큰. value는 앱에 주는 문자열이고 로그에 남기지 않는다. */
    public record IssuedToken(String value, String jti, Instant expiresAt) {
        @Override
        public String toString() {
            return "IssuedToken[jti=" + jti + ", expiresAt=" + expiresAt + "]";
        }
    }

    public record RefreshTokenClaims(long userId, String jti, String familyId, Instant issuedAt, Instant expiresAt) {
    }
}
