package com.example.own.global.security.jwt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.global.security.jwt.JwtTestSupport.MutableClock;
import com.nimbusds.jwt.JWTClaimsSet;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;

/** 토큰 만들기와 Refresh 토큰 읽기 (docs/contracts/jwt.md 'Access 토큰', 'Refresh 토큰'). */
class JwtTokenProviderTest {

    // 01-auth.md 로그인 응답 예시와 같은 시각
    private static final Instant NOW = OffsetDateTime.parse("2026-12-02T23:00:00.789+09:00").toInstant();

    private final MutableClock clock = new MutableClock(NOW);
    private final JwtKeys keys = JwtTestSupport.newKeys("own-test");
    private final JwtConfig config = new JwtConfig();
    private final JwtTokenProvider provider = new JwtTokenProvider(config.jwtEncoder(keys), keys, clock);
    private final JwtDecoder accessDecoder = config.jwtDecoder(keys, clock);

    @Test
    void Access_토큰은_계약의_헤더와_클레임으로_만든다() {
        JwtTokenProvider.IssuedToken token = provider.issueAccess(7);

        assertThat(JwtTestSupport.headerJson(token.value()))
                .contains("\"alg\":\"RS256\"", "\"typ\":\"JWT\"", "\"kid\":\"own-test\"");
        String payload = JwtTestSupport.payloadJson(token.value());
        assertThat(payload).contains(
                "\"iss\":\"own-spring\"", "\"aud\":\"own\"", "\"sub\":\"7\"", "\"token_use\":\"access\"",
                "\"iat\":1796220000", "\"exp\":1796221800", "\"jti\":\"" + token.jti() + "\"");
        // 계약에 없는 클레임은 넣지 않는다 (개인정보, 역할, Refresh의 fam)
        assertThat(payload).doesNotContain("fam", "nickname", "email", "role", "scope");

        assertThat(token.expiresAt()).isEqualTo(Instant.ofEpochSecond(1796221800));
        Jwt decoded = accessDecoder.decode(token.value());
        assertThat(decoded.getSubject()).isEqualTo("7");
    }

    @Test
    void Refresh_토큰은_14일_만료와_묶음_ID를_갖는다() {
        String familyId = JwtTokenProvider.newFamilyId();

        JwtTokenProvider.IssuedToken token = provider.issueRefresh(7, familyId);

        String payload = JwtTestSupport.payloadJson(token.value());
        assertThat(payload).contains("\"token_use\":\"refresh\"", "\"fam\":\"" + familyId + "\"",
                "\"iat\":1796220000", "\"exp\":1797429600");
        assertThat(token.expiresAt()).isEqualTo(OffsetDateTime.parse("2026-12-16T23:00:00+09:00").toInstant());
    }

    @Test
    void 토큰마다_jti가_다르다() {
        assertThat(provider.issueAccess(7).jti()).isNotEqualTo(provider.issueAccess(7).jti());
    }

    @Test
    void 잘못된_사용자_ID나_빈_묶음_ID로는_만들지_않는다() {
        assertThatThrownBy(() -> provider.issueAccess(0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> provider.issueRefresh(7, " ")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void Refresh_토큰을_읽으면_사용자와_묶음과_시각을_돌려준다() {
        JwtTokenProvider.IssuedToken token = provider.issueRefresh(7, "fam-1");

        JwtTokenProvider.RefreshTokenClaims claims = provider.parseRefresh(token.value());

        assertThat(claims.userId()).isEqualTo(7);
        assertThat(claims.jti()).isEqualTo(token.jti());
        assertThat(claims.familyId()).isEqualTo("fam-1");
        assertThat(claims.issuedAt()).isEqualTo(Instant.ofEpochSecond(1796220000));
        assertThat(claims.expiresAt()).isEqualTo(token.expiresAt());
    }

    @Test
    void 서명이_맞고_만료만_된_Refresh_토큰은_REFRESH_TOKEN_EXPIRED() {
        String token = provider.issueRefresh(7, "fam-1").value();
        clock.advance(JwtTokenProvider.REFRESH_TTL);

        assertError(() -> provider.parseRefresh(token), ErrorCode.REFRESH_TOKEN_EXPIRED);
    }

    @Test
    void 만료_1초_전까지는_읽을_수_있다() {
        String token = provider.issueRefresh(7, "fam-1").value();
        clock.set(Instant.ofEpochSecond(1797429599));

        assertThat(provider.parseRefresh(token).userId()).isEqualTo(7);
    }

    @Test
    void Access_토큰을_Refresh_자리에_넣으면_REFRESH_TOKEN_INVALID() {
        String access = provider.issueAccess(7).value();

        assertError(() -> provider.parseRefresh(access), ErrorCode.REFRESH_TOKEN_INVALID);
    }

    @Test
    void 다른_키로_서명한_Refresh_토큰은_만료됐어도_REFRESH_TOKEN_INVALID() {
        JwtKeys otherKeys = JwtTestSupport.newKeys("own-test");
        JwtTokenProvider other = new JwtTokenProvider(config.jwtEncoder(otherKeys), otherKeys, clock);
        String forged = other.issueRefresh(7, "fam-1").value();
        clock.advance(Duration.ofDays(30));

        // 서명이 틀린 토큰에는 만료 여부를 알려 주지 않는다
        assertError(() -> provider.parseRefresh(forged), ErrorCode.REFRESH_TOKEN_INVALID);
    }

    @Test
    void 만료됐고_클레임도_틀리면_REFRESH_TOKEN_INVALID() {
        JWTClaimsSet claims = new JWTClaimsSet.Builder(JwtTestSupport.validAccessClaims(7, NOW).build())
                .claim(OwnJwt.TOKEN_USE, OwnJwt.REFRESH)
                .claim(OwnJwt.FAMILY, "fam-1")
                .issuer("someone-else")
                .build();
        String token = JwtTestSupport.signRs256(keys.privateKey(), "own-test", claims);
        clock.advance(Duration.ofDays(30));

        assertError(() -> provider.parseRefresh(token), ErrorCode.REFRESH_TOKEN_INVALID);
    }

    @Test
    void 묶음_ID가_없는_Refresh_토큰은_REFRESH_TOKEN_INVALID() {
        JWTClaimsSet claims = new JWTClaimsSet.Builder(JwtTestSupport.validAccessClaims(7, NOW).build())
                .claim(OwnJwt.TOKEN_USE, OwnJwt.REFRESH)
                .build();
        String token = JwtTestSupport.signRs256(keys.privateKey(), "own-test", claims);

        assertError(() -> provider.parseRefresh(token), ErrorCode.REFRESH_TOKEN_INVALID);
    }

    @Test
    void jti가_없거나_묶음_ID의_타입이_틀린_Refresh_토큰은_REFRESH_TOKEN_INVALID() {
        JWTClaimsSet noJti = new JWTClaimsSet.Builder(JwtTestSupport.validAccessClaims(7, NOW).build())
                .claim(OwnJwt.TOKEN_USE, OwnJwt.REFRESH).claim(OwnJwt.FAMILY, "fam-1").jwtID(null).build();
        JWTClaimsSet numberFamily = new JWTClaimsSet.Builder(JwtTestSupport.validAccessClaims(7, NOW).build())
                .claim(OwnJwt.TOKEN_USE, OwnJwt.REFRESH).claim(OwnJwt.FAMILY, 123).build();

        assertError(() -> provider.parseRefresh(JwtTestSupport.signRs256(keys.privateKey(), "own-test", noJti)),
                ErrorCode.REFRESH_TOKEN_INVALID);
        assertError(() -> provider.parseRefresh(JwtTestSupport.signRs256(keys.privateKey(), "own-test", numberFamily)),
                ErrorCode.REFRESH_TOKEN_INVALID);
    }

    @Test
    void Refresh_토큰에도_개인정보_클레임을_넣지_않는다() {
        String payload = JwtTestSupport.payloadJson(provider.issueRefresh(7, "fam-1").value());

        assertThat(payload).doesNotContain("nickname", "email", "birth", "gender", "role", "scope");
    }

    @Test
    void IssuedToken을_로그에_찍어도_토큰_값은_나오지_않는다() {
        JwtTokenProvider.IssuedToken token = provider.issueAccess(7);

        assertThat(token.toString()).doesNotContain(token.value()).contains(token.jti());
    }

    @Test
    void 형식이_틀리거나_비어_있으면_REFRESH_TOKEN_INVALID() {
        assertError(() -> provider.parseRefresh("not-a-jwt"), ErrorCode.REFRESH_TOKEN_INVALID);
        assertError(() -> provider.parseRefresh(""), ErrorCode.REFRESH_TOKEN_INVALID);
        assertError(() -> provider.parseRefresh(null), ErrorCode.REFRESH_TOKEN_INVALID);
    }

    private static void assertError(Runnable call, ErrorCode expected) {
        assertThatThrownBy(call::run)
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.errorCode()).isEqualTo(expected));
    }
}
