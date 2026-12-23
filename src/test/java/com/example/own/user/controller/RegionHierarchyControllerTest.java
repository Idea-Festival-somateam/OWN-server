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

/** 지역 3단계 목록 GET /v1/regions/sido, /sigungu, /dong (이슈 #72, PRD BR-17: 전국, 행정동 2026-10-01 기준). */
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
    void 로그인_없이_전국_16개_시도를_받는다() throws Exception {
        mockMvc.perform(get("/v1/regions/sido"))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        [
                          { "code": "11", "name": "서울특별시", "parentCode": null, "level": "SIDO" },
                          { "code": "26", "name": "부산광역시", "parentCode": null, "level": "SIDO" },
                          { "code": "27", "name": "대구광역시", "parentCode": null, "level": "SIDO" },
                          { "code": "28", "name": "인천광역시", "parentCode": null, "level": "SIDO" },
                          { "code": "12", "name": "전남광주통합특별시", "parentCode": null, "level": "SIDO" },
                          { "code": "30", "name": "대전광역시", "parentCode": null, "level": "SIDO" },
                          { "code": "31", "name": "울산광역시", "parentCode": null, "level": "SIDO" },
                          { "code": "36", "name": "세종특별자치시", "parentCode": null, "level": "SIDO" },
                          { "code": "41", "name": "경기도", "parentCode": null, "level": "SIDO" },
                          { "code": "51", "name": "강원특별자치도", "parentCode": null, "level": "SIDO" },
                          { "code": "43", "name": "충청북도", "parentCode": null, "level": "SIDO" },
                          { "code": "44", "name": "충청남도", "parentCode": null, "level": "SIDO" },
                          { "code": "47", "name": "경상북도", "parentCode": null, "level": "SIDO" },
                          { "code": "48", "name": "경상남도", "parentCode": null, "level": "SIDO" },
                          { "code": "50", "name": "제주특별자치도", "parentCode": null, "level": "SIDO" },
                          { "code": "52", "name": "전북특별자치도", "parentCode": null, "level": "SIDO" }
                        ]
                        """, JsonCompareMode.STRICT));
    }

    @Test
    void 통합특별시의_시군구는_옛_광주_5개_구가_먼저고_Region과_같은_코드다() throws Exception {
        mockMvc.perform(get("/v1/regions/sigungu").param("parentCode", "12"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(27))
                .andExpect(jsonPath("$[0].code").value("12210"))
                .andExpect(jsonPath("$[0].name").value("동구"))
                .andExpect(jsonPath("$[0].parentCode").value("12"))
                .andExpect(jsonPath("$[0].level").value("SIGUNGU"))
                .andExpect(jsonPath("$[1].code").value("12240"))
                .andExpect(jsonPath("$[2].code").value("12270"))
                .andExpect(jsonPath("$[3].code").value("12300"))
                .andExpect(jsonPath("$[4].code").value("12330"))
                .andExpect(jsonPath("$[4].name").value("광산구"))
                .andExpect(jsonPath("$[4].parentCode").value("12"))
                .andExpect(jsonPath("$[4].level").value("SIGUNGU"))
                .andExpect(jsonPath("$[5].code").value("12110"))
                .andExpect(jsonPath("$[5].name").value("목포시"))
                .andExpect(jsonPath("$[5].parentCode").value("12"))
                .andExpect(jsonPath("$[5].level").value("SIGUNGU"))
                .andExpect(jsonPath("$[?(@.parentCode != '12')]").isEmpty());
    }

    @ParameterizedTest
    @CsvSource({"11, 25, 11110, 종로구", "26, 16, 26110, 중구", "36, 1, 36110, 세종시", "41, 47, 41111, 수원시 장안구", "50, 2, 50110, 제주시"})
    void 시도마다_그_시도의_시군구만_받는다(String sido, int count, String firstCode, String firstName) throws Exception {
        mockMvc.perform(get("/v1/regions/sigungu").param("parentCode", sido))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(count))
                .andExpect(jsonPath("$[0].code").value(firstCode))
                .andExpect(jsonPath("$[0].name").value(firstName))
                .andExpect(jsonPath("$[?(@.parentCode != '" + sido + "')]").isEmpty())
                .andExpect(jsonPath("$[?(@.level != 'SIGUNGU')]").isEmpty());
    }

    @Test
    void 시와_구가_붙은_이름은_띄어서_준다() throws Exception {
        mockMvc.perform(get("/v1/regions/sigungu").param("parentCode", "41"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.code == '41281')].name").value("고양시 덕양구"));
    }

    @Test
    void 동구의_읍면동을_데이터_순서로_받는다() throws Exception {
        mockMvc.perform(get("/v1/regions/dong").param("parentCode", "12210"))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        [
                          { "code": "1221052500", "name": "충장동", "parentCode": "12210", "level": "DONG" },
                          { "code": "1221054500", "name": "동명동", "parentCode": "12210", "level": "DONG" },
                          { "code": "1221056000", "name": "계림1동", "parentCode": "12210", "level": "DONG" },
                          { "code": "1221057000", "name": "계림2동", "parentCode": "12210", "level": "DONG" },
                          { "code": "1221059000", "name": "산수1동", "parentCode": "12210", "level": "DONG" },
                          { "code": "1221060000", "name": "산수2동", "parentCode": "12210", "level": "DONG" },
                          { "code": "1221062000", "name": "지산1동", "parentCode": "12210", "level": "DONG" },
                          { "code": "1221063000", "name": "지산2동", "parentCode": "12210", "level": "DONG" },
                          { "code": "1221065500", "name": "서남동", "parentCode": "12210", "level": "DONG" },
                          { "code": "1221068500", "name": "학동", "parentCode": "12210", "level": "DONG" },
                          { "code": "1221071000", "name": "학운동", "parentCode": "12210", "level": "DONG" },
                          { "code": "1221073000", "name": "지원1동", "parentCode": "12210", "level": "DONG" },
                          { "code": "1221074000", "name": "지원2동", "parentCode": "12210", "level": "DONG" }
                        ]
                        """, JsonCompareMode.STRICT));
    }

    @Test
    void 읍면동은_코드_순서가_아니라_데이터_순서다() throws Exception {
        mockMvc.perform(get("/v1/regions/dong").param("parentCode", "12300"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(27))
                .andExpect(jsonPath("$[0].code").value("1230051000"))
                .andExpect(jsonPath("$[0].name").value("중흥1동"))
                .andExpect(jsonPath("$[25].name").value("건국동"))
                .andExpect(jsonPath("$[26].code").value("1230053500"))
                .andExpect(jsonPath("$[26].name").value("중흥동"));
    }

    @ParameterizedTest
    @CsvSource({"12210, 13", "12240, 18", "12270, 17", "12300, 27", "12330, 21", "11680, 22", "36110, 25", "41281, 21"})
    void 시군구마다_그_시군구의_읍면동만_받는다(String sigungu, int count) throws Exception {
        mockMvc.perform(get("/v1/regions/dong").param("parentCode", sigungu))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(count))
                .andExpect(jsonPath("$[?(@.parentCode != '" + sigungu + "')]").isEmpty())
                .andExpect(jsonPath("$[?(@.level != 'DONG')]").isEmpty());
    }

    @ParameterizedTest
    @CsvSource({
            "/v1/regions/sigungu, SEOUL",
            "/v1/regions/sigungu, GWANGJU",
            "/v1/regions/sigungu, 99",
            "/v1/regions/sigungu, 12300",
            "/v1/regions/sigungu, ' 12'",
            "/v1/regions/dong, 12",
            "/v1/regions/dong, BUK_GU",
            "/v1/regions/dong, 99999",
            "/v1/regions/dong, 1221052500",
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
            "/v1/regions/sido", "/v1/regions/sigungu?parentCode=12", "/v1/regions/dong?parentCode=12300"})
    void 올바른_토큰을_보내도_같은_목록을_받는다(String path) throws Exception {
        String token = tokenProvider.issueAccess(7).value();

        mockMvc.perform(get(path).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").exists());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/v1/regions/sido", "/v1/regions/sigungu?parentCode=12", "/v1/regions/dong?parentCode=12300"})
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
            "/v1/regions/sido", "/v1/regions/sigungu?parentCode=12", "/v1/regions/dong?parentCode=12300"})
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
