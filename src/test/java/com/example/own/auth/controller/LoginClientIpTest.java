package com.example.own.auth.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

import com.example.own.auth.repository.LoginRateLimiter;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * 속도 제한에 쓰는 IP를 진짜 톰캣으로 확인한다. 테스트 요청은 127.0.0.1에서 오므로 내부 프록시가 보낸 것과 같다.
 * 프록시 IP로 세면 모든 사용자가 한 사람처럼 묶여서 같이 막힌다.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class LoginClientIpTest {

    @LocalServerPort
    int port;

    @MockitoBean
    LoginRateLimiter rateLimiter;

    @Test
    void 프록시가_알려_준_사용자_IP로_센다() throws Exception {
        assertThat(login("203.0.113.7")).isEqualTo(429);

        verify(rateLimiter).tryAcquire("203.0.113.7");
    }

    @Test
    void 사용자가_헤더를_지어내도_프록시가_마지막에_붙인_IP로_센다() throws Exception {
        assertThat(login("1.1.1.1, 203.0.113.8")).isEqualTo(429);

        verify(rateLimiter).tryAcquire("203.0.113.8");
    }

    private int login(String forwardedFor) throws Exception {
        try (HttpClient client = HttpClient.newHttpClient()) {
            return client.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/v1/auth/login"))
                    .header("Content-Type", "application/json")
                    .header("X-Forwarded-For", forwardedFor)
                    .POST(HttpRequest.BodyPublishers.ofString(
                            "{\"email\":\"user@example.com\",\"password\":\"Own!2026pw\"}"))
                    .build(), HttpResponse.BodyHandlers.discarding()).statusCode();
        }
    }
}
