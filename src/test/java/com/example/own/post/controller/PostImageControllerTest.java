package com.example.own.post.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.global.storage.ImageStorage;
import com.example.own.global.storage.ImageType;
import com.example.own.global.storage.ImageUploadLimiter;
import com.example.own.global.storage.TestImages;
import com.example.own.global.storage.UploadedImage;
import com.example.own.support.UserRows;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** contracts/api/03-posts.md의 POST /v1/posts/images. S3는 가짜(ImageStorage)로 바꾼다. */
@SpringBootTest
@Transactional
class PostImageControllerTest {

    static final String URL = "https://own-images.s3.ap-northeast-2.amazonaws.com/post/x.jpg";

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    JwtTokenProvider tokenProvider;

    @MockitoBean
    ImageStorage imageStorage;

    @MockitoBean
    ImageUploadLimiter uploadLimiter;

    MockMvc mockMvc;
    long userId;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        userId = UserRows.insert(jdbc, "me@example.com", "셔틀콕");
        when(imageStorage.store(anyString(), anyString(), any())).thenReturn(URL);
        when(uploadLimiter.tryAcquire(userId)).thenReturn(true);
    }

    @Test
    void jpg를_올리면_201과_S3_주소를_돌려준다() throws Exception {
        upload(image("a.jpg", "image/jpeg", TestImages.jpeg(1000)))
                .andExpect(status().isCreated())
                .andExpect(content().json("{\"imageUrl\":\"" + URL + "\"}", JsonCompareMode.STRICT));
    }

    @Test
    void png도_올릴_수_있다() throws Exception {
        upload(image("a.png", "image/png", TestImages.png(1000))).andExpect(status().isCreated());

        ArgumentCaptor<UploadedImage> stored = ArgumentCaptor.forClass(UploadedImage.class);
        verify(imageStorage).store(eq("post"), anyString(), stored.capture());
        assertThat(stored.getValue().type()).isEqualTo(ImageType.PNG);
    }

    @Test
    void 파일_이름은_post_폴더의_작성자ID_초단위시각이다() throws Exception {
        long before = System.currentTimeMillis() / 1000;

        upload(image("a.jpg", "image/jpeg", TestImages.jpeg(1000))).andExpect(status().isCreated());

        ArgumentCaptor<String> baseName = ArgumentCaptor.forClass(String.class);
        verify(imageStorage).store(eq("post"), baseName.capture(), any());
        String[] parts = baseName.getValue().split("_");
        assertThat(parts[0]).isEqualTo(String.valueOf(userId));
        assertThat(Long.parseLong(parts[1])).isBetween(before, System.currentTimeMillis() / 1000);
    }

    @Test
    void jpg_png가_아니면_415_UNSUPPORTED_FILE_TYPE이고_저장하지_않는다() throws Exception {
        expectError(upload(image("a.gif", "image/gif", TestImages.gif(1000))), 415, "UNSUPPORTED_FILE_TYPE");

        verifyNoInteractions(imageStorage);
    }

    @Test
    void 이름과_Content_Type만_jpg인_파일도_415_UNSUPPORTED_FILE_TYPE() throws Exception {
        expectError(upload(image("a.jpg", "image/jpeg", "not an image".getBytes())), 415, "UNSUPPORTED_FILE_TYPE");

        verifyNoInteractions(imageStorage);
    }

    @Test
    void 사진이_5MB를_넘으면_413_FILE_TOO_LARGE이고_저장하지_않는다() throws Exception {
        expectError(upload(image("big.jpg", "image/jpeg", TestImages.jpeg(5 * 1024 * 1024 + 1))), 413, "FILE_TOO_LARGE");

        verifyNoInteractions(imageStorage);
    }

    @Test
    void file_필드가_없으면_400_INVALID_REQUEST() throws Exception {
        expectError(upload(new MockMultipartFile("photo", "a.jpg", "image/jpeg", TestImages.jpeg(100))),
                400, "INVALID_REQUEST");

        verifyNoInteractions(imageStorage);
    }

    @Test
    void 빈_파일이면_400_INVALID_REQUEST() throws Exception {
        expectError(upload(image("a.jpg", "image/jpeg", new byte[0])), 400, "INVALID_REQUEST");
    }

    @Test
    void multipart가_아닌_요청이면_400_INVALID_REQUEST() throws Exception {
        expectError(mockMvc.perform(post("/v1/posts/images").header("Authorization", bearer())
                .contentType(MediaType.APPLICATION_JSON).content("{\"file\":\"x\"}")), 400, "INVALID_REQUEST");

        verifyNoInteractions(imageStorage);
    }

    @Test
    void S3_저장이_실패하면_500_INTERNAL_ERROR() throws Exception {
        when(imageStorage.store(anyString(), anyString(), any())).thenThrow(new IllegalStateException("S3 down"));

        expectError(upload(image("a.jpg", "image/jpeg", TestImages.jpeg(100))), 500, "INTERNAL_ERROR");
    }

    @Test
    void 토큰의_회원이_DB에_없으면_404_USER_NOT_FOUND이고_저장하지_않는다() throws Exception {
        expectError(mockMvc.perform(multipart("/v1/posts/images")
                .file(image("a.jpg", "image/jpeg", TestImages.jpeg(100)))
                .header("Authorization", "Bearer " + tokenProvider.issueAccess(userId + 1000).value())),
                404, "USER_NOT_FOUND");

        verifyNoInteractions(imageStorage);
    }

    @Test
    void 오늘_30번을_다_올렸으면_429_RATE_LIMITED이고_저장하지_않는다() throws Exception {
        when(uploadLimiter.tryAcquire(userId)).thenReturn(false);

        expectError(upload(image("a.jpg", "image/jpeg", TestImages.jpeg(100))), 429, "RATE_LIMITED");

        verifyNoInteractions(imageStorage);
    }

    @Test
    void 형식이_틀린_파일은_횟수에_세지_않는다() throws Exception {
        upload(image("a.gif", "image/gif", TestImages.gif(1000))).andExpect(status().is(415));

        verifyNoInteractions(uploadLimiter);
    }

    @Test
    void 토큰이_없으면_401_UNAUTHORIZED() throws Exception {
        expectError(mockMvc.perform(multipart("/v1/posts/images")
                .file(image("a.jpg", "image/jpeg", TestImages.jpeg(100)))), 401, "UNAUTHORIZED");

        verifyNoInteractions(imageStorage);
    }

    private ResultActions upload(MockMultipartFile file) throws Exception {
        return mockMvc.perform(multipart("/v1/posts/images").file(file).header("Authorization", bearer()));
    }

    private static MockMultipartFile image(String name, String contentType, byte[] content) {
        return new MockMultipartFile("file", name, contentType, content);
    }

    private String bearer() {
        return "Bearer " + tokenProvider.issueAccess(userId).value();
    }

    private static ResultActions expectError(ResultActions result, int status, String code) throws Exception {
        return result.andExpect(status().is(status))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.details").isArray());
    }
}
