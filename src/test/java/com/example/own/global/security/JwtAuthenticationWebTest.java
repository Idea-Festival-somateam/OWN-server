package com.example.own.global.security;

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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;

/**
 * HTTP 요청에서의 토큰 인증 (docs/contracts/jwt.md '실패했을 때', CLAUDE.md 3번).
 * 아직 실제 회원 API가 없어서 테스트용 엔드포인트로 확인한다.
 */
@SpringBootTest
@Import(JwtAuthenticationWebTest.ProbeController.class)
class JwtAuthenticationWebTest {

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
    void 올바른_Access_토큰이면_토큰의_사용자_ID로_요청을_처리한다() throws Exception {
        String token = tokenProvider.issueAccess(7).value();

        mockMvc.perform(get("/test/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(content().string("7"));
    }

    @Test
    void 쿼리로_보낸_사용자_ID는_무시하고_토큰의_사용자를_쓴다() throws Exception {
        String token = tokenProvider.issueAccess(7).value();

        mockMvc.perform(get("/test/me").param("userId", "999").header("Authorization", "Bearer " + token))
                .andExpect(content().string("7"));
    }

    @Test
    void 토큰이_없으면_UNAUTHORIZED() throws Exception {
        expect401(mockMvc.perform(get("/test/me")), "UNAUTHORIZED");
    }

    @Test
    void Bearer가_아니거나_형식이_틀리면_UNAUTHORIZED() throws Exception {
        String token = tokenProvider.issueAccess(7).value();

        expect401(mockMvc.perform(get("/test/me").header("Authorization", "Basic " + token)), "UNAUTHORIZED");
        expect401(mockMvc.perform(get("/test/me").header("Authorization", "Bearer not-a-jwt")), "UNAUTHORIZED");
    }

    @Test
    void 만료된_토큰은_TOKEN_EXPIRED() throws Exception {
        String expired = JwtTestSupport.signRs256(keys.privateKey(), keys.keyId(),
                JwtTestSupport.validAccessClaims(7, Instant.now().minus(Duration.ofMinutes(31))).build());

        expect401(mockMvc.perform(get("/test/me").header("Authorization", "Bearer " + expired)), "TOKEN_EXPIRED")
                .andExpect(jsonPath("$.message").value(""));
    }

    @Test
    void 다른_키로_서명한_만료_토큰은_TOKEN_EXPIRED가_아니라_UNAUTHORIZED() throws Exception {
        JwtKeys other = JwtTestSupport.newKeys(keys.keyId());
        String forged = JwtTestSupport.signRs256(other.privateKey(), keys.keyId(),
                JwtTestSupport.validAccessClaims(7, Instant.now().minus(Duration.ofMinutes(31))).build());

        expect401(mockMvc.perform(get("/test/me").header("Authorization", "Bearer " + forged)), "UNAUTHORIZED");
    }

    @Test
    void Refresh_토큰으로는_API를_부를_수_없다() throws Exception {
        String refresh = tokenProvider.issueRefresh(7, JwtTokenProvider.newFamilyId()).value();

        expect401(mockMvc.perform(get("/test/me").header("Authorization", "Bearer " + refresh)), "UNAUTHORIZED");
    }

    @Test
    void 토큰을_URL_쿼리로_보내면_받지_않는다() throws Exception {
        String token = tokenProvider.issueAccess(7).value();

        expect401(mockMvc.perform(get("/test/me").param("access_token", token)), "UNAUTHORIZED");
    }

    @Test
    void 공개_API는_토큰_없이_쓸_수_있다() throws Exception {
        // 컨트롤러가 있든 없든(404, 405 등) 인증 단계에서 막히지(401) 않는다는 것을 본다
        int status = mockMvc.perform(get("/v1/posts")).andReturn().getResponse().getStatus();
        org.assertj.core.api.Assertions.assertThat(status).isNotEqualTo(401);
    }

    @Test
    void 재발급_로그인_같은_인증_공개_API는_만료된_Access_토큰_헤더를_무시한다() throws Exception {
        // 무시하지 않으면 재발급 요청이 TOKEN_EXPIRED로 막혀 앱이 재발급을 끝없이 반복한다.
        // 본문이 없어서 400이지만, 인증 단계에서 막히지(401) 않는다는 것을 본다
        String expired = expiredAccessToken();
        for (String path : java.util.List.of("/v1/auth/reissue", "/v1/auth/login", "/v1/auth/signup")) {
            mockMvc.perform(post(path).header("Authorization", "Bearer " + expired))
                    .andExpect(status().isBadRequest());
        }
        mockMvc.perform(get("/v1/auth/nicknames/availability").param("nickname", "셔틀콕").header("Authorization", "Bearer not-a-jwt"))
                .andExpect(status().isOk());
    }

    @Test
    void 로그아웃은_회원_API라_만료된_토큰이면_TOKEN_EXPIRED() throws Exception {
        expect401(mockMvc.perform(post("/v1/auth/logout").header("Authorization", "Bearer " + expiredAccessToken())),
                "TOKEN_EXPIRED");
    }

    // jwt.md '공개 API에 토큰을 보냈을 때': 공개 API도 잘못된 토큰이면 401 (비회원으로 처리하지 않는다)
    @Test
    void 공개_API도_만료된_토큰을_보내면_TOKEN_EXPIRED() throws Exception {
        expect401(mockMvc.perform(get("/v1/posts").header("Authorization", "Bearer " + expiredAccessToken())),
                "TOKEN_EXPIRED");
    }

    @Test
    void 공개_API도_위조된_토큰을_보내면_UNAUTHORIZED() throws Exception {
        JwtKeys other = JwtTestSupport.newKeys(keys.keyId());
        String forged = JwtTestSupport.signRs256(other.privateKey(), keys.keyId(),
                JwtTestSupport.validAccessClaims(7, Instant.now()).build());

        expect401(mockMvc.perform(get("/v1/posts").header("Authorization", "Bearer " + forged)), "UNAUTHORIZED");
    }

    @Test
    void kid나_iss가_틀린_토큰은_HTTP에서도_UNAUTHORIZED() throws Exception {
        String wrongKid = JwtTestSupport.signRs256(keys.privateKey(), "other-kid",
                JwtTestSupport.validAccessClaims(7, Instant.now()).build());
        String wrongIss = JwtTestSupport.signRs256(keys.privateKey(), keys.keyId(),
                JwtTestSupport.validAccessClaims(7, Instant.now()).issuer("someone-else").build());

        expect401(mockMvc.perform(get("/test/me").header("Authorization", "Bearer " + wrongKid)), "UNAUTHORIZED");
        expect401(mockMvc.perform(get("/test/me").header("Authorization", "Bearer " + wrongIss)), "UNAUTHORIZED");
    }

    @Test
    void 빈_Bearer_토큰이나_폼_본문의_토큰은_받지_않는다() throws Exception {
        String token = tokenProvider.issueAccess(7).value();

        expect401(mockMvc.perform(get("/test/me").header("Authorization", "Bearer ")), "UNAUTHORIZED");
        expect401(mockMvc.perform(post("/test/me")
                .contentType("application/x-www-form-urlencoded").content("access_token=" + token)), "UNAUTHORIZED");
    }

    private String expiredAccessToken() {
        return JwtTestSupport.signRs256(keys.privateKey(), keys.keyId(),
                JwtTestSupport.validAccessClaims(7, Instant.now().minus(Duration.ofMinutes(31))).build());
    }

    @Test
    void 로그인한_사용자도_내부_API는_쓸_수_없다() throws Exception {
        String token = tokenProvider.issueAccess(7).value();

        // 내부 API는 X-Internal-Token만 본다. 사용자 Access 토큰은 인증으로 치지 않는다
        mockMvc.perform(get("/internal/v1/users/summaries").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    private static ResultActions expect401(ResultActions result, String code) throws Exception {
        return result.andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.details").isArray());
    }

    /** 테스트에서만 쓰는 엔드포인트. /test/** 는 공개 목록에 없으므로 로그인이 필요하다. */
    @RestController
    static class ProbeController {

        @GetMapping("/test/me")
        String me(@CurrentUser Long userId) {
            return String.valueOf(userId);
        }

    }
}
