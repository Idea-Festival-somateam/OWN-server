package com.example.own.global.security.jwt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.own.global.security.jwt.JwtTestSupport.MutableClock;
import com.nimbusds.jwt.JWTClaimsSet;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;

/**
 * Access 토큰 검증 규칙 1~6 (docs/contracts/jwt.md '검증 규칙').
 * 각 규칙을 하나씩 어긴 토큰이 거부되는지, 만료만 어긴 경우에만 '만료'로 구분되는지 본다.
 */
class AccessTokenValidationTest {

    private static final Instant NOW = Instant.ofEpochSecond(1796220000);
    private static final String KID = "own-test";

    private final MutableClock clock = new MutableClock(NOW);
    private final JwtKeys keys = JwtTestSupport.newKeys(KID);
    private final JwtDecoder decoder = new JwtConfig().jwtDecoder(keys, clock);

    @Test
    void 계약대로_만든_토큰은_통과한다() {
        assertThat(decoder.decode(sign(c -> c)).getSubject()).isEqualTo("7");
    }

    @Test
    void 규칙1_RS256이_아닌_알고리즘은_거부한다() {
        JWTClaimsSet claims = JwtTestSupport.validAccessClaims(7, NOW).build();
        // 공개 키를 HMAC 비밀 키로 쓰는 고전적인 공격
        byte[] publicKeyAsSecret = keys.publicKey().getEncoded();

        assertRejected(JwtTestSupport.signHs256(publicKeyAsSecret, KID, claims), false);
        assertRejected(JwtTestSupport.unsigned(claims), false);
    }

    @Test
    void 규칙2_kid가_없거나_다르면_거부한다() {
        JWTClaimsSet claims = JwtTestSupport.validAccessClaims(7, NOW).build();

        assertRejected(JwtTestSupport.signRs256(keys.privateKey(), null, claims), false);
        assertRejected(JwtTestSupport.signRs256(keys.privateKey(), "other-kid", claims), false);
    }

    @Test
    void 규칙2_다른_키로_서명하면_거부한다() {
        JwtKeys other = JwtTestSupport.newKeys(KID);
        JWTClaimsSet claims = JwtTestSupport.validAccessClaims(7, NOW).build();

        assertRejected(JwtTestSupport.signRs256(other.privateKey(), KID, claims), false);
    }

    @Test
    void 규칙3_iss나_aud가_다르면_거부한다() {
        assertRejected(sign(c -> c.issuer("someone-else")), false);
        assertRejected(sign(c -> c.issuer(null)), false);
        assertRejected(sign(c -> c.audience("other")), false);
        assertRejected(sign(c -> c.audience((String) null)), false);
        // aud는 own 하나여야 한다. 다른 값이 섞인 배열은 받지 않는다
        assertRejected(sign(c -> c.audience(java.util.List.of("own", "other"))), false);
    }

    @Test
    void 규칙4_token_use가_access가_아니면_거부한다() {
        assertRejected(sign(c -> c.claim(OwnJwt.TOKEN_USE, OwnJwt.REFRESH).claim(OwnJwt.FAMILY, "f")), false);
        assertRejected(sign(c -> c.claim(OwnJwt.TOKEN_USE, null)), false);
    }

    @Test
    void 규칙5_sub가_양수인_숫자_문자열이_아니면_거부한다() {
        assertRejected(sign(c -> c.subject("abc")), false);
        assertRejected(sign(c -> c.subject("0")), false);
        assertRejected(sign(c -> c.subject("-7")), false);
        assertRejected(sign(c -> c.subject("007")), false);
        assertRejected(sign(c -> c.subject("99999999999999999999")), false);
        assertRejected(sign(c -> c.subject(null)), false);
    }

    @Test
    void Access_토큰의_jti는_검증_규칙에_없어서_없어도_통과한다() {
        // Nest와 같은 규칙(1~6)을 쓰기 위해서다. Spring이 만드는 토큰에는 항상 jti가 있다.
        assertThat(decoder.decode(sign(c -> c.jwtID(null))).getSubject()).isEqualTo("7");
    }

    @Test
    void 클레임_타입이_이상해도_예외가_아니라_거부로_끝난다() {
        // 서명은 맞는데 값의 타입이 틀린 토큰. 500이 아니라 401이 나야 한다
        assertRejected(sign(c -> c.claim(OwnJwt.TOKEN_USE, 1)), false);
        assertRejected(sign(c -> c.claim(OwnJwt.TOKEN_USE, java.util.List.of("access"))), false);
        assertRejected(sign(c -> c.claim("aud", 7)), false);
    }

    @Test
    void 규칙6_exp가_지나면_만료로_구분해서_거부한다() {
        String token = sign(c -> c);
        clock.set(NOW.plus(Duration.ofMinutes(30)));   // exp와 같은 순간: 'exp 전'이 아니다

        assertRejected(token, true);
    }

    @Test
    void 규칙6_만료_1초_전까지는_통과한다_허용_오차_없음() {
        String token = sign(c -> c);

        clock.set(NOW.plus(Duration.ofMinutes(30)).minusSeconds(1));
        assertThat(decoder.decode(token).getSubject()).isEqualTo("7");

        // Spring Security 기본값(60초 여유)이 남아 있으면 이 경우가 통과해 버린다
        clock.set(NOW.plus(Duration.ofMinutes(30)).plusSeconds(1));
        assertRejected(token, true);
    }

    @Test
    void exp가_없으면_만료가_아니라_잘못된_토큰이다() {
        assertRejected(sign(c -> c.expirationTime(null)), false);
    }

    @Test
    void 만료됐고_다른_규칙도_어기면_만료로_알려_주지_않는다() {
        String token = sign(c -> c.issuer("someone-else"));
        clock.advance(Duration.ofHours(1));

        assertRejected(token, false);
    }

    @Test
    void 다른_키로_서명했고_만료됐으면_만료로_알려_주지_않는다() {
        JwtKeys other = JwtTestSupport.newKeys(KID);
        String token = JwtTestSupport.signRs256(other.privateKey(), KID,
                JwtTestSupport.validAccessClaims(7, NOW.minus(Duration.ofHours(2))).build());

        assertRejected(token, false);
    }

    @Test
    void 만들어진_시각이_서버보다_조금_뒤여도_exp_전이면_통과한다() {
        // 서버 시계가 조금 어긋나도 iat로는 거부하지 않는다. 계약의 검증 규칙에 iat는 없다.
        String token = sign(c -> c.issueTime(Date.from(NOW.plusSeconds(5))));

        assertThat(decoder.decode(token).getSubject()).isEqualTo("7");
    }

    private String sign(UnaryOperator<JWTClaimsSet.Builder> change) {
        JWTClaimsSet claims = change.apply(JwtTestSupport.validAccessClaims(7, NOW)).build();
        return JwtTestSupport.signRs256(keys.privateKey(), KID, claims);
    }

    private void assertRejected(String token, boolean onlyExpired) {
        assertThatThrownBy(() -> decoder.decode(token))
                .isInstanceOf(JwtException.class)
                .satisfies(e -> assertThat(OwnJwt.isOnlyExpired(e)).as("만료로만 구분되는지").isEqualTo(onlyExpired));
    }
}
