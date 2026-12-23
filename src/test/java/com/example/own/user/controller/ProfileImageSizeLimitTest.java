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
    void 휴대폰_원본처럼_큰_15MB_사진도_연결이_끊기지_않고_413_FILE_TOO_LARGE() throws Exception {
        HttpResponse<String> response = upload(15 * MB);

        assertThat(response.statusCode()).isEqualTo(413);
        assertThat(response.body()).contains("\"code\":\"FILE_TOO_LARGE\"");
        verifyNoInteractions(imageStorage);
    }

    /** 영상 분석은 사진 여러 장을 한 번에 받는다. 13장은 Tomcat이 아니라 서버 규칙으로 거절돼야 한다 */
    @Test
    void 사진_열세_장을_한_번에_보내면_INVALID_FRAME_COUNT() throws Exception {
        String boundary = "own-boundary";
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        for (String field : new String[] {"sport=BADMINTON", "motion=BADMINTON_SMASH", "consent=true"}) {
            body.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + field.split("=")[0]
                    + "\"\r\n\r\n" + field.split("=")[1] + "\r\n").getBytes(StandardCharsets.UTF_8));
        }
        for (int i = 0; i < 13; i++) {
            body.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"frames\"; filename=\"" + i
                    + ".png\"\r\nContent-Type: image/png\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            body.write(TestImages.png(MB));
            body.write("\r\n".getBytes(StandardCharsets.UTF_8));
        }
        body.write(("--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));

        HttpResponse<String> response = post("/v1/ai/video-analyses", boundary, body);

        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(response.body()).contains("\"code\":\"INVALID_FRAME_COUNT\"");
    }

    private HttpResponse<String> upload(int fileSize) throws Exception {
        String boundary = "own-boundary";
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.write(("--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"file\"; filename=\"big.jpg\"\r\n"
                + "Content-Type: image/jpeg\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        body.write(TestImages.jpeg(fileSize));
        body.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));

        return post("/v1/me/profile-image", boundary, body);
    }

    private HttpResponse<String> post(String path, String boundary, ByteArrayOutputStream body) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Authorization", "Bearer " + tokenProvider.issueAccess(7).value())
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
                .build();
        try (HttpClient client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build()) {
            return client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        }
    }
}
