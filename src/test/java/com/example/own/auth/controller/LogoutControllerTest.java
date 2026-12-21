package com.example.own.auth.controller;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.auth.repository.RefreshTokenStore;
import com.example.own.global.config.ClockConfig;
import com.example.own.global.security.jwt.JwtKeys;
import com.example.own.global.security.jwt.JwtTokenProvider;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** contracts/api/01-auth.md의 로그아웃 API. 만료된 Access 토큰은 JwtAuthenticationWebTest가 확인한다. */
@SpringBootTest
class LogoutControllerTest {

    @Autowired
    WebApplicationContext context;

    @Autowired
    JwtTokenProvider tokenProvider;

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
    void 내_Refresh_토큰이면_그_묶음을_폐기하고_본문_없이_204() throws Exception {
        logout(7, json(tokenProvider.issueRefresh(7, "fam-1").value()))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        verify(refreshTokenStore).revokeFamily(7, "fam-1");
    }

    @Test
    void 다른_사람의_Refresh_토큰이면_204지만_폐기하지_않는다() throws Exception {
        logout(7, json(tokenProvider.issueRefresh(8, "fam-8").value())).andExpect(status().isNoContent());

        verifyNoInteractions(refreshTokenStore);
    }

    @Test
    void 만료된_Refresh_토큰이나_Access_토큰을_보내도_204() throws Exception {
        Clock fifteenDaysAgo = Clock.fixed(Instant.now().minus(Duration.ofDays(15)), ClockConfig.SEOUL);
        String expired = new JwtTokenProvider(encoder, keys, fifteenDaysAgo).issueRefresh(7, "fam-1").value();

        logout(7, json(expired)).andExpect(status().isNoContent());
        logout(7, json(tokenProvider.issueAccess(7).value())).andExpect(status().isNoContent());

        verifyNoInteractions(refreshTokenStore);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"refreshToken\":\"not-a-jwt\"}", "{\"refreshToken\":\"\"}", "{\"refreshToken\":null}", "{}"})
    void 잘못되거나_빈_Refresh_토큰을_보내도_204(String body) throws Exception {
        logout(7, body).andExpect(status().isNoContent());

        verifyNoInteractions(refreshTokenStore);
    }

    @Test
    void Access_토큰이_없으면_UNAUTHORIZED이고_폐기하지_않는다() throws Exception {
        mockMvc.perform(post("/v1/auth/logout").contentType(MediaType.APPLICATION_JSON)
                        .content(json(tokenProvider.issueRefresh(7, "fam-1").value())))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        verifyNoInteractions(refreshTokenStore);
    }

    private ResultActions logout(long userId, String body) throws Exception {
        return mockMvc.perform(post("/v1/auth/logout")
                .header("Authorization", "Bearer " + tokenProvider.issueAccess(userId).value())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static String json(String refreshToken) {
        return "{\"refreshToken\":\"" + refreshToken + "\"}";
    }
}
