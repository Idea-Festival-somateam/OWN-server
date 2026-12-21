package com.example.own.auth.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.matchesPattern;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.auth.repository.RefreshTokenStore;
import com.example.own.auth.repository.RefreshTokenStore.RotateResult;
import com.example.own.global.config.ClockConfig;
import com.example.own.global.security.jwt.JwtKeys;
import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.global.security.jwt.JwtTokenProvider.RefreshTokenClaims;
import com.jayway.jsonpath.JsonPath;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.EnumSource.Mode;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** contracts/api/01-auth.md의 토큰 재발급 API. 쓴 토큰을 알아채는 부분은 RefreshTokenStoreRedisTest가 확인한다. */
@SpringBootTest
class TokenReissueControllerTest {

    static final String KOREAN_TIME = "\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\+09:00";

    @Autowired
    WebApplicationContext context;

    @Autowired
    JwtTokenProvider tokenProvider;

    @Autowired
    JwtDecoder accessDecoder;

    @Autowired
    JwtEncoder encoder;

    @Autowired
    JwtKeys keys;

    @MockitoBean
    RefreshTokenStore refreshTokenStore;

    MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    void 쓸_수_있는_토큰이면_같은_묶음의_새_토큰_네_필드를_준다() throws Exception {
        stubRotate(RotateResult.ROTATED);
        String oldToken = tokenProvider.issueRefresh(7, "fam-1").value();

        String body = reissue(oldToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$.accessTokenExpiresAt").value(matchesPattern(KOREAN_TIME)))
                .andExpect(jsonPath("$.refreshTokenExpiresAt").value(matchesPattern(KOREAN_TIME)))
                .andReturn().getResponse().getContentAsString();

        RefreshTokenClaims before = tokenProvider.parseRefresh(oldToken);
        RefreshTokenClaims after = tokenProvider.parseRefresh(JsonPath.read(body, "$.refreshToken"));
        assertThat(accessDecoder.decode(JsonPath.read(body, "$.accessToken")).getSubject()).isEqualTo("7");
        assertThat(after.userId()).isEqualTo(7);
        assertThat(after.familyId()).isEqualTo("fam-1");
        assertThat(after.jti()).isNotEqualTo(before.jti());
        verify(refreshTokenStore).rotate(
                eq(7L), eq("fam-1"), eq(before.jti()), eq(after.jti()), any(), eq(after.expiresAt()));
    }

    @ParameterizedTest
    @EnumSource(value = RotateResult.class, names = "ROTATED", mode = Mode.EXCLUDE)
    void 기록에_없거나_이미_쓴_토큰이면_REFRESH_TOKEN_INVALID이고_토큰을_주지_않는다(RotateResult result) throws Exception {
        stubRotate(result);

        expectError(reissue(tokenProvider.issueRefresh(7, "fam-1").value()), 401, "REFRESH_TOKEN_INVALID")
                .andExpect(jsonPath("$.refreshToken").doesNotExist());
    }

    @Test
    void 만료된_토큰은_REFRESH_TOKEN_EXPIRED() throws Exception {
        Clock fifteenDaysAgo = Clock.fixed(Instant.now().minus(Duration.ofDays(15)), ClockConfig.SEOUL);
        String expired = new JwtTokenProvider(encoder, keys, fifteenDaysAgo).issueRefresh(7, "fam-1").value();

        expectError(reissue(expired), 401, "REFRESH_TOKEN_EXPIRED");
        verifyNoInteractions(refreshTokenStore);
    }

    @Test
    void Access_토큰이나_잘못된_토큰으로는_재발급할_수_없다() throws Exception {
        expectError(reissue(tokenProvider.issueAccess(7).value()), 401, "REFRESH_TOKEN_INVALID");
        expectError(reissue("not-a-jwt"), 401, "REFRESH_TOKEN_INVALID");
        verifyNoInteractions(refreshTokenStore);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"refreshToken\":\"\"}", "{\"refreshToken\":null}"})
    void 토큰을_보내지_않으면_INVALID_REQUEST(String body) throws Exception {
        expectError(mockMvc.perform(post("/v1/auth/reissue").contentType(MediaType.APPLICATION_JSON).content(body)),
                400, "INVALID_REQUEST");
    }

    private void stubRotate(RotateResult result) {
        when(refreshTokenStore.rotate(anyLong(), anyString(), anyString(), anyString(), any(), any()))
                .thenReturn(result);
    }

    private ResultActions reissue(String refreshToken) throws Exception {
        return mockMvc.perform(post("/v1/auth/reissue").contentType(MediaType.APPLICATION_JSON)
                .content("{\"refreshToken\":\"" + refreshToken + "\"}"));
    }

    private static ResultActions expectError(ResultActions result, int status, String code) throws Exception {
        return result.andExpect(status().is(status))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.details").isArray());
    }
}
