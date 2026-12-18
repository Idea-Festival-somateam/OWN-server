package com.example.own.global.security;

import com.example.own.global.error.ErrorCode;
import com.example.own.global.security.jwt.OwnJwt;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

/**
 * 인증 실패를 401로 응답한다 (docs/contracts/jwt.md '실패했을 때').
 * 서명과 클레임이 모두 맞고 만료만 됐으면 TOKEN_EXPIRED, 토큰이 없거나 그 밖의 실패는 UNAUTHORIZED.
 */
@Component
public class TokenAuthenticationEntryPoint implements AuthenticationEntryPoint {

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response, AuthenticationException e)
            throws IOException {
        ErrorCode code = OwnJwt.isOnlyExpired(e) ? ErrorCode.TOKEN_EXPIRED : ErrorCode.UNAUTHORIZED;
        SecurityErrorWriter.write(response, code);
    }
}
