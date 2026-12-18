package com.example.own.global.security.jwt;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtValidationException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

/**
 * OWN JWT의 고정 값과 검증 규칙. 원문은 docs/contracts/jwt.md다. Nest도 같은 규칙으로 검증한다.
 */
public final class OwnJwt {

    public static final String ISSUER = "own-spring";
    public static final String AUDIENCE = "own";
    public static final String TOKEN_USE = "token_use";
    public static final String FAMILY = "fam";
    public static final String ACCESS = "access";
    public static final String REFRESH = "refresh";

    /** 만료만 실패했을 때의 오류 코드. 이것만 있으면 TOKEN_EXPIRED(Refresh는 REFRESH_TOKEN_EXPIRED)로 응답한다. */
    static final String EXPIRED_ERROR = "own_token_expired";

    private static final Pattern USER_ID = Pattern.compile("[1-9][0-9]{0,18}");

    private OwnJwt() {
    }

    /**
     * 검증 규칙 1~6 (docs/contracts/jwt.md '검증 규칙').
     * 1번(alg = RS256)과 2번의 서명은 디코더의 서명 검사가, 나머지는 여기 검증기가 맡는다.
     * 서명이 틀리면 검증기까지 오지 않으므로, 만료 여부는 서명이 맞는 토큰에서만 알 수 있다.
     */
    static NimbusJwtDecoder decoder(JwtKeys keys, Clock clock, String tokenUse) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey(keys.publicKey())
                .signatureAlgorithm(SignatureAlgorithm.RS256)
                .build();
        // 기본 검증기(만료 60초 여유 포함)를 쓰지 않고 계약의 규칙으로 바꾼다.
        decoder.setJwtValidator(validator(keys.keyId(), clock, tokenUse));
        return decoder;
    }

    static OAuth2TokenValidator<Jwt> validator(String keyId, Clock clock, String tokenUse) {
        // 클레임 값은 Object로 받아 타입부터 확인한다. 타입이 이상해도 예외(500)가 아니라 거부(401)가 되게 한다.
        List<OAuth2TokenValidator<Jwt>> validators = new ArrayList<>(List.of(
                keyIdValidator(keyId),
                new JwtIssuerValidator(ISSUER),
                // 규칙 3: aud는 own 하나다. 다른 값이 섞인 배열도 받지 않는다
                new JwtClaimValidator<Object>(JwtClaimNames.AUD,
                        aud -> aud instanceof Collection<?> c && c.size() == 1 && c.contains(AUDIENCE)),
                new JwtClaimValidator<Object>(TOKEN_USE, tokenUse::equals),
                new JwtClaimValidator<Object>(JwtClaimNames.SUB, OwnJwt::isUserId),
                expiryValidator(clock)));
        if (REFRESH.equals(tokenUse)) {
            // Refresh 토큰은 Spring만 읽는다. 서버 기록을 jti와 fam으로 찾으므로 둘 다 있어야 한다.
            // Access 토큰의 jti는 Nest와 같은 검증 규칙(1~6)에 없어서 확인하지 않는다.
            validators.add(new JwtClaimValidator<Object>(JwtClaimNames.JTI, jti -> jti instanceof String s && !s.isBlank()));
            validators.add(new JwtClaimValidator<Object>(FAMILY, fam -> fam instanceof String s && !s.isBlank()));
        }
        return new DelegatingOAuth2TokenValidator<>(validators);
    }

    /** 실패 원인이 만료 하나뿐인지. 서명·클레임이 하나라도 틀렸으면 false다. */
    public static boolean isOnlyExpired(Throwable error) {
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (t instanceof JwtValidationException validation) {
                return !validation.getErrors().isEmpty()
                        && validation.getErrors().stream().allMatch(e -> EXPIRED_ERROR.equals(e.getErrorCode()));
            }
        }
        return false;
    }

    /** 규칙 5: 양의 정수인 숫자 문자열. 앞자리 0은 받지 않는다 ("007"은 거부). */
    static boolean isUserId(Object value) {
        if (!(value instanceof String sub) || !USER_ID.matcher(sub).matches()) {
            return false;
        }
        try {
            Long.parseLong(sub);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private static OAuth2TokenValidator<Jwt> keyIdValidator(String keyId) {
        return jwt -> keyId.equals(jwt.getHeaders().get("kid"))
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "kid가 맞지 않는다", null));
    }

    /** 6번: 서버 시간이 exp 전이어야 한다. 허용 오차는 없다. */
    private static OAuth2TokenValidator<Jwt> expiryValidator(Clock clock) {
        return jwt -> {
            Instant expiresAt = jwt.getExpiresAt();
            if (expiresAt == null) {
                return OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "exp가 없다", null));
            }
            return clock.instant().isBefore(expiresAt)
                    ? OAuth2TokenValidatorResult.success()
                    : OAuth2TokenValidatorResult.failure(new OAuth2Error(EXPIRED_ERROR, "만료됐다", null));
        };
    }
}
