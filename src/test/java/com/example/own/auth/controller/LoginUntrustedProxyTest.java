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
 * TRUSTED_PROXIES에 없는 주소에서 온 X-Forwarded-For는 믿지 않는다.
 * 테스트 요청은 127.0.0.1에서 오고, 여기서는 다른 주소만 프록시로 믿게 한다.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = "TRUSTED_PROXIES=192\\.0\\.2\\.1")
class LoginUntrustedProxyTest {

    @LocalServerPort
    int port;

    @MockitoBean
    LoginRateLimiter rateLimiter;

    @Test
    void 믿지_않는_주소에서_온_헤더는_무시하고_접속한_IP로_센다() throws Exception {
        try (HttpClient client = HttpClient.newHttpClient()) {
            int status = client.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/v1/auth/login"))
                    .header("Content-Type", "application/json")
                    .header("X-Forwarded-For", "203.0.113.9")
                    .POST(HttpRequest.BodyPublishers.ofString(
                            "{\"email\":\"user@example.com\",\"password\":\"Own!2026pw\"}"))
                    .build(), HttpResponse.BodyHandlers.discarding()).statusCode();
            assertThat(status).isEqualTo(429);
        }
        verify(rateLimiter).tryAcquire("127.0.0.1");
    }
}
