package com.example.own.global.security.jwt;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * JWT 키 설정. 값은 환경 변수 JWT_PRIVATE_KEY, JWT_PUBLIC_KEY, JWT_KEY_ID로 넣는다 (docs/contracts/jwt.md '키').
 *
 * @param privateKey RSA 개인 키 PEM (PKCS#8). Spring 서버에만 둔다
 * @param publicKey  RSA 공개 키 PEM. Nest도 같은 값을 쓴다
 * @param keyId      토큰 헤더 kid
 */
@ConfigurationProperties("own.jwt")
public record JwtProperties(String privateKey, String publicKey, String keyId) {

    /** 키 값이 로그나 예외 메시지에 찍히지 않게 한다. */
    @Override
    public String toString() {
        return "JwtProperties[keyId=" + keyId + "]";
    }
}
