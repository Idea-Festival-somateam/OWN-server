package com.example.own.global.config;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** 앱을 웹 브라우저로 띄웠을 때의 CORS. 허용한 주소에만 허용 헤더를 준다. */
@SpringBootTest(properties = "own.cors.allowed-origins=http://localhost:8081, https://own.example.com/")
class CorsTest {

    private static final String WEB = "http://localhost:8081";

    @Autowired
    WebApplicationContext context;

    MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "POST", "PUT", "PATCH", "DELETE"})
    void 허용한_주소의_사전_요청은_토큰이_없어도_통과한다(String method) throws Exception {
        mockMvc.perform(options("/v1/me").header(HttpHeaders.ORIGIN, WEB)
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, method)
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "authorization, content-type"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, WEB))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_HEADERS, "authorization, content-type"));
    }

    @Test
    void 끝에_빗금을_붙여_적은_주소도_허용한다() throws Exception {
        mockMvc.perform(get("/v1/sports").header(HttpHeaders.ORIGIN, "https://own.example.com"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "https://own.example.com"));
    }

    /** 401에도 허용 헤더가 있어야 앱이 code를 읽고 토큰을 다시 받는다 */
    @Test
    void 에러_응답에도_허용_헤더가_붙는다() throws Exception {
        mockMvc.perform(get("/v1/me").header(HttpHeaders.ORIGIN, WEB))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, WEB));
    }

    @Test
    void 허용하지_않은_주소는_허용_헤더를_받지_못하지만_요청은_그대로_처리된다() throws Exception {
        mockMvc.perform(options("/v1/me").header(HttpHeaders.ORIGIN, "https://evil.example.com")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
        mockMvc.perform(get("/v1/sports").header(HttpHeaders.ORIGIN, "https://evil.example.com"))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    }

    @Test
    void 내부_API에는_허용한_주소여도_CORS를_열지_않는다() throws Exception {
        mockMvc.perform(options("/internal/v1/users/summaries").header(HttpHeaders.ORIGIN, WEB)
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    }
}
