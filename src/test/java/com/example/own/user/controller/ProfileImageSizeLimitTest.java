package com.example.own.user.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;

import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.global.storage.ImageStorage;
import com.example.own.global.storage.TestImages;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * 진짜 Tomcat에서 5MB를 넘는 사진이 413 FILE_TOO_LARGE로 끝나는지 본다.
 * MockMvc는 multipart 크기 설정(spring.servlet.multipart)과 Tomcat의 본문 버리기를 적용하지 않아서 따로 확인한다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ProfileImageSizeLimitTest {

    static final int MB = 1024 * 1024;

    @LocalServerPort
    int port;

    @Autowired
    JwtTokenProvider tokenProvider;

    @MockitoBean
    ImageStorage imageStorage;

    @Test
    void 서버에_6MB_사진을_보내면_413_FILE_TOO_LARGE() throws Exception {
        HttpResponse<String> response = upload(6 * MB);

        assertThat(response.statusCode()).isEqualTo(413);
        assertThat(response.body()).contains("\"code\":\"FILE_TOO_LARGE\"");
        verifyNoInteractions(imageStorage);
    }

    @Test
    void 휴대폰_원본처럼_큰_20MB_사진도_연결이_끊기지_않고_413_FILE_TOO_LARGE() throws Exception {
        HttpResponse<String> response = upload(20 * MB);

        assertThat(response.statusCode()).isEqualTo(413);
        assertThat(response.body()).contains("\"code\":\"FILE_TOO_LARGE\"");
        verifyNoInteractions(imageStorage);
    }

    private HttpResponse<String> upload(int fileSize) throws Exception {
        String boundary = "own-boundary";
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.write(("--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"file\"; filename=\"big.jpg\"\r\n"
                + "Content-Type: image/jpeg\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        body.write(TestImages.jpeg(fileSize));
        body.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));

        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/v1/me/profile-image"))
                .header("Authorization", "Bearer " + tokenProvider.issueAccess(7).value())
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
                .build();
        try (HttpClient client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build()) {
            return client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        }
    }
}
