package com.example.own.internal.security;

import com.example.own.global.error.ErrorCode;
import com.example.own.global.security.SecurityErrorWriter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * /internal/** 요청의 X-Internal-Token을 확인한다 (contracts/api/07-server-to-server.md). 사용자 JWT와는 따로다.
 * 헤더가 없거나 값이 다르면 401 UNAUTHORIZED. 서버에 토큰이 설정되지 않았으면 모두 401이다 (열어 두지 않는다).
 *
 * <p>빈으로 등록하지 않는다. 빈으로 두면 Spring Boot가 모든 요청에 거는 서블릿 필터로도 등록해 버린다.
 * {@link InternalSecurityConfig}가 내부 API 체인에만 넣는다. 토큰 값은 로그에 남기지 않는다.
 */
public class InternalTokenFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Internal-Token";
    static final String AUTHORITY = "INTERNAL";

    private final byte[] expected;

    public InternalTokenFilter(InternalApiProperties properties) {
        this.expected = properties.tokenConfigured() ? properties.token().getBytes(StandardCharsets.UTF_8) : null;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String token = request.getHeader(HEADER);
        if (expected == null || token == null
                // 길이와 내용을 같은 시간에 비교해서, 응답 시간으로 토큰을 알아낼 수 없게 한다
                || !MessageDigest.isEqual(expected, token.getBytes(StandardCharsets.UTF_8))) {
            SecurityErrorWriter.write(response, ErrorCode.UNAUTHORIZED);
            return;
        }
        var authentication = UsernamePasswordAuthenticationToken.authenticated(
                "nest", null, List.of(new SimpleGrantedAuthority(AUTHORITY)));
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        try {
            chain.doFilter(request, response);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
