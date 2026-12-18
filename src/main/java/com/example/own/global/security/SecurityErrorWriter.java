package com.example.own.global.security;

import com.example.own.global.error.ErrorCode;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.http.MediaType;

/**
 * 필터 단계에서 나는 401·403은 컨트롤러 밖이라 GlobalExceptionHandler가 못 잡는다.
 * 그래서 공통 에러 형식을 여기서 직접 쓴다. 코드와 문구는 ErrorCode 값이라 따옴표가 없다.
 */
public final class SecurityErrorWriter {

    private SecurityErrorWriter() {
    }

    public static void write(HttpServletResponse response, ErrorCode code) throws IOException {
        response.setStatus(code.status());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(
                "{\"code\":\"" + code.name() + "\",\"message\":\"" + code.message() + "\",\"details\":[]}");
    }
}
