package com.example.own.internal.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 내부 API 설정. 값은 환경 변수 INTERNAL_API_TOKEN으로 넣는다 (contracts/api/07-server-to-server.md).
 * Nest도 같은 값을 갖고 X-Internal-Token 헤더로 보낸다.
 *
 * @param token 서비스끼리 나눠 갖는 비밀 값. 앞뒤 공백·줄바꿈은 지운다 (파일로 넣을 때 끝 줄바꿈 대비).
 *              비어 있으면 /internal/** 요청을 모두 401로 막는다
 */
@ConfigurationProperties("own.internal")
public record InternalApiProperties(String token) {

    public InternalApiProperties {
        token = token == null ? null : token.strip();
    }

    public boolean tokenConfigured() {
        return token != null && !token.isBlank();
    }

    /** 토큰 값이 로그나 예외 메시지에 찍히지 않게 한다. */
    @Override
    public String toString() {
        return "InternalApiProperties[tokenConfigured=" + tokenConfigured() + "]";
    }
}
