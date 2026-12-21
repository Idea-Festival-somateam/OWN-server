package com.example.own.auth.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.matchesPattern;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.auth.repository.LoginRateLimiter;
import com.example.own.auth.repository.RefreshTokenStore;
import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.global.security.jwt.JwtTokenProvider.RefreshTokenClaims;
import com.example.own.support.UserRows;
import com.example.own.user.domain.Gender;
import com.example.own.user.domain.Level;
import com.example.own.user.domain.Region;
import com.example.own.user.domain.Sport;
import com.example.own.user.domain.SportPreference;
import com.example.own.user.domain.User;
import com.example.own.user.repository.UserRepository;
import com.jayway.jsonpath.JsonPath;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** contracts/api/01-auth.md의 로그인 API. Redis만 가짜로 바꾼다. */
@SpringBootTest
@Transactional
class LoginControllerTest {

    static final String KOREAN_TIME = "\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\+09:00";
    static final String VALID = "{\"email\":\"user@example.com\",\"password\":\"Own!2026pw\"}";

    @Autowired
    WebApplicationContext context;

    @Autowired
    UserRepository userRepository;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    JwtDecoder accessDecoder;

    @Autowired
    JwtTokenProvider tokenProvider;

    @MockitoBean
    LoginRateLimiter rateLimiter;

    @MockitoBean
    RefreshTokenStore refreshTokenStore;

    MockMvc mockMvc;
    long userId;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        when(rateLimiter.tryAcquire(anyString())).thenReturn(true);
        userId = userRepository.saveAndFlush(User.signUp("user@example.com", passwordEncoder.encode("Own!2026pw"),
                "셔틀콕", LocalDate.of(2008, 3, 15), Gender.FEMALE, Instant.now())).getId();
    }

    @Test
    void 이메일과_비밀번호가_맞으면_200과_토큰_사용자_정보를_준다() throws Exception {
        login(VALID)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(5))
                .andExpect(jsonPath("$.accessTokenExpiresAt").value(matchesPattern(KOREAN_TIME)))
                .andExpect(jsonPath("$.refreshTokenExpiresAt").value(matchesPattern(KOREAN_TIME)))
                .andExpect(jsonPath("$.user.length()").value(4))
                .andExpect(jsonPath("$.user.userId").value(userId))
                .andExpect(jsonPath("$.user.nickname").value("셔틀콕"))
                .andExpect(jsonPath("$.user.profileImageUrl").isEmpty())
                .andExpect(jsonPath("$.user.onboardingCompleted").value(false));
    }

    @Test
    void 관심_종목과_활동_지역을_정한_회원은_onboardingCompleted가_true다() throws Exception {
        UserRows.insertRegions(jdbc, userId, Region.BUK_GU);
        UserRows.insertSports(jdbc, userId, new SportPreference(Sport.BADMINTON, null, Level.BEGINNER));

        login(VALID)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.onboardingCompleted").value(true));
    }

    @Test
    void 받은_토큰은_로그인한_사용자의_것이고_Refresh_토큰은_기록된다() throws Exception {
        String body = login(VALID).andReturn().getResponse().getContentAsString();

        RefreshTokenClaims refresh = tokenProvider.parseRefresh(JsonPath.read(body, "$.refreshToken"));
        assertThat(accessDecoder.decode(JsonPath.read(body, "$.accessToken")).getSubject())
                .isEqualTo(String.valueOf(userId));
        assertThat(refresh.userId()).isEqualTo(userId);
        verify(refreshTokenStore).saveNewFamily(
                eq(userId), eq(refresh.jti()), eq(refresh.familyId()), any(), eq(refresh.expiresAt()));
    }

    @Test
    void 로그인할_때마다_새_묶음을_만든다() throws Exception {
        login(VALID);
        login(VALID);

        ArgumentCaptor<String> families = ArgumentCaptor.forClass(String.class);
        verify(refreshTokenStore, times(2)).saveNewFamily(anyLong(), anyString(), families.capture(), any(), any());
        assertThat(families.getAllValues()).doesNotHaveDuplicates();
    }

    @Test
    void 이메일은_대소문자가_달라도_로그인된다() throws Exception {
        login(VALID.replace("user@example.com", "User@Example.COM")).andExpect(status().isOk());
    }

    @Test
    void 비밀번호가_틀린_것과_없는_이메일은_응답이_똑같다() throws Exception {
        String wrongPassword = expectError(login(VALID.replace("Own!2026pw", "own!2026pw")), 401, "LOGIN_FAILED")
                .andReturn().getResponse().getContentAsString();
        String unknownEmail = expectError(login(VALID.replace("user@", "nobody@")), 401, "LOGIN_FAILED")
                .andReturn().getResponse().getContentAsString();

        assertThat(wrongPassword).isEqualTo(unknownEmail);
        verifyNoInteractions(refreshTokenStore);
    }

    @Test
    void 요청이_너무_많으면_비밀번호가_맞아도_RATE_LIMITED() throws Exception {
        when(rateLimiter.tryAcquire("127.0.0.1")).thenReturn(false);

        expectError(login(VALID), 429, "RATE_LIMITED");
        verifyNoInteractions(refreshTokenStore);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}",
            "{\"email\":\"user@example.com\"}",
            "{\"password\":\"Own!2026pw\"}",
            "{\"email\":\"not-an-email\",\"password\":\"Own!2026pw\"}",
            "{\"email\":\"user@example.com\",\"password\":\"\"}"})
    void 필수값이_없거나_형식이_틀리면_INVALID_REQUEST(String body) throws Exception {
        expectError(login(body), 400, "INVALID_REQUEST");
    }

    @Test
    void 서버_오류는_로그인_실패와_다른_코드로_준다() throws Exception {
        doThrow(new QueryTimeoutException("redis")).when(refreshTokenStore)
                .saveNewFamily(anyLong(), anyString(), anyString(), any(), any());

        expectError(login(VALID), 500, "INTERNAL_ERROR");
    }

    private ResultActions login(String body) throws Exception {
        return mockMvc.perform(post("/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static ResultActions expectError(ResultActions result, int status, String code) throws Exception {
        return result.andExpect(status().is(status))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.details").isArray());
    }
}
