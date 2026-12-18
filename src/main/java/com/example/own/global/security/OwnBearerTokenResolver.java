package com.example.own.global.security;

import static org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher.pathPattern;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpMethod;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

/**
 * Authorization: Bearer 헤더에서 Access 토큰을 꺼낸다. URL 쿼리·폼 본문의 토큰은 받지 않는다 (docs/contracts/jwt.md).
 *
 * <p>01-auth의 공개 API(가입, 로그인, 재발급 등)에서는 헤더가 있어도 무시한다. 이 API들은 Access 토큰을 쓰지 않는다.
 * 앱이 만료된 Access 토큰을 계속 붙여 보내도 재발급이 TOKEN_EXPIRED로 막히지 않게 하려는 것이다.
 * 그렇지 않으면 앱은 TOKEN_EXPIRED를 받고 다시 재발급을 부르는 일을 끝없이 반복한다.
 * 로그아웃은 '회원' API라 여기에 넣지 않는다.
 */
public class OwnBearerTokenResolver implements BearerTokenResolver {

    /** 01-auth.md에서 권한이 '공개'인 경로. SecurityConfig의 공개 목록과 같아야 한다. */
    static final RequestMatcher AUTH_PUBLIC_ENDPOINTS = new OrRequestMatcher(
            pathPattern(HttpMethod.POST, "/v1/auth/email-codes"),
            pathPattern(HttpMethod.POST, "/v1/auth/email-codes/verify"),
            pathPattern(HttpMethod.POST, "/v1/auth/signup"),
            pathPattern(HttpMethod.POST, "/v1/auth/login"),
            pathPattern(HttpMethod.POST, "/v1/auth/reissue"),
            pathPattern(HttpMethod.GET, "/v1/auth/nicknames/availability"),
            pathPattern(HttpMethod.GET, "/v1/terms"));

    private final DefaultBearerTokenResolver delegate = new DefaultBearerTokenResolver();

    @Override
    public String resolve(HttpServletRequest request) {
        if (AUTH_PUBLIC_ENDPOINTS.matches(request)) {
            return null;
        }
        return delegate.resolve(request);
    }
}
