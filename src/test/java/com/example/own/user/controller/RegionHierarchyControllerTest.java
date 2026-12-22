package com.example.own.user.controller;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.global.security.jwt.JwtKeys;
import com.example.own.global.security.jwt.JwtTestSupport;
import com.example.own.global.security.jwt.JwtTokenProvider;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** 지역 3단계 목록 GET /v1/regions/sido, /sigungu, /dong (이슈 #72, PRD BR-17: 광주 5개 구). */
@SpringBootTest
class RegionHierarchyControllerTest {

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
    void 로그인_없이_시도_목록을_받는다_서비스_지역은_광주뿐이다() throws Exception {
        mockMvc.perform(get("/v1/regions/sido"))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        [
                          { "code": "GWANGJU", "name": "광주", "parentCode": null, "level": "SIDO" }
                        ]
                        """, JsonCompareMode.STRICT));
    }

    @Test
    void 광주의_시군구는_Region과_같은_코드로_5개_구를_받는다() throws Exception {
        mockMvc.perform(get("/v1/regions/sigungu").param("parentCode", "GWANGJU"))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        [
                          { "code": "DONG_GU", "name": "동구", "parentCode": "GWANGJU", "level": "SIGUNGU" },
                          { "code": "SEO_GU", "name": "서구", "parentCode": "GWANGJU", "level": "SIGUNGU" },
                          { "code": "NAM_GU", "name": "남구", "parentCode": "GWANGJU", "level": "SIGUNGU" },
                          { "code": "BUK_GU", "name": "북구", "parentCode": "GWANGJU", "level": "SIGUNGU" },
                          { "code": "GWANGSAN_GU", "name": "광산구", "parentCode": "GWANGJU", "level": "SIGUNGU" }
                        ]
                        """, JsonCompareMode.STRICT));
    }

    @Test
    void 동구의_읍면동을_행정동_코드_순서로_받는다() throws Exception {
        mockMvc.perform(get("/v1/regions/dong").param("parentCode", "DONG_GU"))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        [
                          { "code": "1221052500", "name": "충장동", "parentCode": "DONG_GU", "level": "DONG" },
                          { "code": "1221054500", "name": "동명동", "parentCode": "DONG_GU", "level": "DONG" },
                          { "code": "1221056000", "name": "계림1동", "parentCode": "DONG_GU", "level": "DONG" },
                          { "code": "1221057000", "name": "계림2동", "parentCode": "DONG_GU", "level": "DONG" },
                          { "code": "1221059000", "name": "산수1동", "parentCode": "DONG_GU", "level": "DONG" },
                          { "code": "1221060000", "name": "산수2동", "parentCode": "DONG_GU", "level": "DONG" },
                          { "code": "1221062000", "name": "지산1동", "parentCode": "DONG_GU", "level": "DONG" },
                          { "code": "1221063000", "name": "지산2동", "parentCode": "DONG_GU", "level": "DONG" },
                          { "code": "1221065500", "name": "서남동", "parentCode": "DONG_GU", "level": "DONG" },
                          { "code": "1221068500", "name": "학동", "parentCode": "DONG_GU", "level": "DONG" },
                          { "code": "1221071000", "name": "학운동", "parentCode": "DONG_GU", "level": "DONG" },
                          { "code": "1221073000", "name": "지원1동", "parentCode": "DONG_GU", "level": "DONG" },
                          { "code": "1221074000", "name": "지원2동", "parentCode": "DONG_GU", "level": "DONG" }
                        ]
                        """, JsonCompareMode.STRICT));
    }

    @ParameterizedTest
    @CsvSource({"DONG_GU, 13", "SEO_GU, 18", "NAM_GU, 17", "BUK_GU, 27", "GWANGSAN_GU, 21"})
    void 구마다_그_구의_읍면동만_받는다(String sigungu, int count) throws Exception {
        mockMvc.perform(get("/v1/regions/dong").param("parentCode", sigungu))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(count))
                .andExpect(jsonPath("$[?(@.parentCode != '" + sigungu + "')]").isEmpty())
                .andExpect(jsonPath("$[?(@.level != 'DONG')]").isEmpty());
    }

    @ParameterizedTest
    @CsvSource({
            "/v1/regions/sigungu, SEOUL",
            "/v1/regions/sigungu, gwangju",
            "/v1/regions/dong, GWANGJU",
            "/v1/regions/dong, SEOCHO_GU",
            "/v1/regions/dong, 1221052500",
            "/v1/regions/dong, buk_gu",
            "/v1/regions/sigungu, ''",
            "/v1/regions/dong, ''"
    })
    void 없는_상위_코드는_INVALID_REQUEST(String path, String parentCode) throws Exception {
        mockMvc.perform(get(path).param("parentCode", parentCode))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.details").isArray());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/v1/regions/sigungu", "/v1/regions/dong"})
    void 상위_코드가_없으면_INVALID_REQUEST(String path) throws Exception {
        mockMvc.perform(get(path))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/v1/regions/sido", "/v1/regions/sigungu?parentCode=GWANGJU", "/v1/regions/dong?parentCode=BUK_GU"})
    void 올바른_토큰을_보내도_같은_목록을_받는다(String path) throws Exception {
        String token = tokenProvider.issueAccess(7).value();

        mockMvc.perform(get(path).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").exists());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/v1/regions/sido", "/v1/regions/sigungu?parentCode=GWANGJU", "/v1/regions/dong?parentCode=BUK_GU"})
    void 공개_API여도_만료된_토큰을_보내면_TOKEN_EXPIRED(String path) throws Exception {
        String expired = JwtTestSupport.signRs256(keys.privateKey(), keys.keyId(),
                JwtTestSupport.validAccessClaims(7, Instant.now().minus(Duration.ofMinutes(31))).build());

        mockMvc.perform(get(path).header("Authorization", "Bearer " + expired))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("TOKEN_EXPIRED"))
                .andExpect(jsonPath("$.details").isArray());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/v1/regions/sido", "/v1/regions/sigungu?parentCode=GWANGJU", "/v1/regions/dong?parentCode=BUK_GU"})
    void 공개_API여도_틀린_토큰을_보내면_UNAUTHORIZED(String path) throws Exception {
        mockMvc.perform(get(path).header("Authorization", "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.details").isArray());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/v1/regions/sido", "/v1/regions/sigungu", "/v1/regions/dong"})
    void GET만_공개라_토큰_없는_POST는_401(String path) throws Exception {
        mockMvc.perform(post(path))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }
}
