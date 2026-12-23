package com.example.own.club.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.matches;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.global.storage.ImageStorage;
import com.example.own.global.storage.ImageUploadLimiter;
import com.example.own.global.storage.TestImages;
import com.example.own.support.UserRows;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/**
 * contracts/api/09-club.md의 POST /v1/clubs/images. S3는 가짜(ImageStorage)로 바꾼다.
 * 파일 검사 자체는 프로필·모집글과 같은 UploadedImage가 맡아서 그쪽 테스트에 있다.
 */
@SpringBootTest
@Transactional
class ClubImageControllerTest {

    static final String URL = "https://own-images.s3.ap-northeast-2.amazonaws.com/club/x.jpg";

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

    MockMvc mvc;
    long userId;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        userId = UserRows.insert(jdbc, "셔틀콕");
        when(imageStorage.store(anyString(), anyString(), any())).thenReturn(URL);
        when(uploadLimiter.tryAcquire(userId)).thenReturn(true);
    }

    private ResultActions upload(byte[] bytes, long asUser) throws Exception {
        return mvc.perform(multipart("/v1/clubs/images")
                .file(new MockMultipartFile("file", "a.jpg", "image/jpeg", bytes))
                .header("Authorization", "Bearer " + tokenProvider.issueAccess(asUser).value()));
    }

    private void assertRejected(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
        verifyNoInteractions(imageStorage);
    }

    @Test
    void 올리면_201과_주소를_주고_club_폴더에_사용자ID로_저장한다() throws Exception {
        upload(TestImages.jpeg(1000), userId)
                .andExpect(status().isCreated())
                .andExpect(content().json("{\"imageUrl\":\"" + URL + "\"}", JsonCompareMode.STRICT));

        verify(imageStorage).store(eq("club"), matches(userId + "_\\d+"), any());
    }

    @Test
    void jpg_png가_아니면_415_UNSUPPORTED_FILE_TYPE() throws Exception {
        assertRejected(upload(TestImages.gif(1000), userId), 415, "UNSUPPORTED_FILE_TYPE");
    }

    @Test
    void 사진이_5MB를_넘으면_413_FILE_TOO_LARGE() throws Exception {
        assertRejected(upload(TestImages.jpeg(5 * 1024 * 1024 + 1), userId), 413, "FILE_TOO_LARGE");
    }

    @Test
    void 파일이_없으면_400_INVALID_REQUEST() throws Exception {
        assertRejected(mvc.perform(multipart("/v1/clubs/images")
                .header("Authorization", "Bearer " + tokenProvider.issueAccess(userId).value())), 400, "INVALID_REQUEST");
    }

    @Test
    void 오늘_30번을_다_올렸으면_429_RATE_LIMITED() throws Exception {
        when(uploadLimiter.tryAcquire(userId)).thenReturn(false);

        assertRejected(upload(TestImages.jpeg(1000), userId), 429, "RATE_LIMITED");
    }

    @Test
    void 토큰의_회원이_DB에_없으면_404_USER_NOT_FOUND() throws Exception {
        assertRejected(upload(TestImages.jpeg(1000), userId + 1000), 404, "USER_NOT_FOUND");
    }

    @Test
    void 로그인하지_않으면_401_UNAUTHORIZED() throws Exception {
        assertRejected(mvc.perform(multipart("/v1/clubs/images")
                .file(new MockMultipartFile("file", "a.jpg", "image/jpeg", TestImages.jpeg(1000)))), 401, "UNAUTHORIZED");
    }
}
