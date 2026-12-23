package com.example.own.user.controller;

import static org.hamcrest.Matchers.contains;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.global.security.jwt.JwtKeys;
import com.example.own.global.security.jwt.JwtTestSupport;
import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.user.domain.Region;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** contracts/api/02-profile.md의 GET /v1/sports, GET /v1/regions (PRD BR-17, BR-18). */
@SpringBootTest
class CodeListControllerTest {

    @Autowired
    WebApplicationContext context;

    @Autowired
    JwtTokenProvider tokenProvider;

    @Autowired
    JwtKeys keys;

    MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    void 로그인_없이_종목_목록을_고정_15개와_기타_순서로_받는다() throws Exception {
        mockMvc.perform(get("/v1/sports"))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        [
                          { "code": "BADMINTON", "name": "배드민턴" },
                          { "code": "SOCCER", "name": "축구" },
                          { "code": "FUTSAL", "name": "풋살" },
                          { "code": "BASKETBALL", "name": "농구" },
                          { "code": "BASEBALL", "name": "야구" },
                          { "code": "VOLLEYBALL", "name": "배구" },
                          { "code": "TABLE_TENNIS", "name": "탁구" },
                          { "code": "TENNIS", "name": "테니스" },
                          { "code": "BOWLING", "name": "볼링" },
                          { "code": "RUNNING", "name": "러닝" },
                          { "code": "CYCLING", "name": "자전거" },
                          { "code": "HIKING", "name": "등산" },
                          { "code": "FITNESS", "name": "헬스" },
                          { "code": "SWIMMING", "name": "수영" },
                          { "code": "CLIMBING", "name": "클라이밍" },
                          { "code": "OTHER", "name": "기타" }
                        ]
                        """, JsonCompareMode.STRICT));
    }

    @Test
    void 로그인_없이_전국_256개_시군구를_시도를_붙인_이름으로_받는다() throws Exception {
        mockMvc.perform(get("/v1/regions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(256))
                .andExpect(jsonPath("$[0].code").value("11110"))
                .andExpect(jsonPath("$[0].name").value("서울 종로구"))
                .andExpect(jsonPath("$[?(@.code == '12300')].name").value("광주 북구"))
                .andExpect(jsonPath("$[?(@.code == '12110')].name").value("전남 목포시"))
                .andExpect(jsonPath("$[?(@.code == '26350')].name").value("부산 해운대구"))
                .andExpect(jsonPath("$[?(@.code == '36110')].name").value("세종"))
                .andExpect(jsonPath("$[?(@.code == '41281')].name").value("경기 고양시 덕양구"))
                .andExpect(jsonPath("$[*].code", contains(Region.values().stream().map(Region::code).toArray())));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/v1/sports", "/v1/regions"})
    void 올바른_토큰을_보내도_같은_목록을_받는다(String path) throws Exception {
        String token = tokenProvider.issueAccess(7).value();

        mockMvc.perform(get(path).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").exists());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/v1/sports", "/v1/regions"})
    void 공개_API여도_만료된_토큰을_보내면_TOKEN_EXPIRED(String path) throws Exception {
        String expired = JwtTestSupport.signRs256(keys.privateKey(), keys.keyId(),
                JwtTestSupport.validAccessClaims(7, Instant.now().minus(Duration.ofMinutes(31))).build());

        mockMvc.perform(get(path).header("Authorization", "Bearer " + expired))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("TOKEN_EXPIRED"))
                .andExpect(jsonPath("$.details").isArray());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/v1/sports", "/v1/regions"})
    void 공개_API여도_틀린_토큰을_보내면_UNAUTHORIZED(String path) throws Exception {
        mockMvc.perform(get(path).header("Authorization", "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.details").isArray());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/v1/sports", "/v1/regions"})
    void GET만_공개라_토큰_없는_POST는_401(String path) throws Exception {
        mockMvc.perform(post(path))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }
}
