package com.example.own.internal;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.internal.security.InternalTokenFilter;
import com.example.own.support.UserRows;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.stream.Collectors;
import java.util.stream.LongStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** X-Internal-Token 인증과 POST /internal/v1/users/summaries (contracts/api/07-server-to-server.md). */
@SpringBootTest
@Transactional
class InternalUserControllerTest {

    /** src/test/resources/application.properties의 own.internal.token */
    static final String TOKEN = "test-internal-token";

    @Autowired
    WebApplicationContext context;

    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    JwtTokenProvider tokenProvider;

    @PersistenceContext
    EntityManager entityManager;

    long aliceId;
    long bobId;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        aliceId = UserRows.insert(jdbc, "alice@example.com", "앨리스");
        bobId = UserRows.insert(jdbc, "bob@example.com", "밥");
        jdbc.update("update users set profile_image_url = ? where id = ?",
                "https://bucket.s3.ap-northeast-2.amazonaws.com/profile/a.jpg", aliceId);
    }

    // ---------- 인증 ----------

    @Test
    void 토큰이_없으면_401_UNAUTHORIZED() throws Exception {
        expect401(mvc.perform(post("/internal/v1/users/summaries")
                .contentType(MediaType.APPLICATION_JSON).content(body(aliceId))));
    }

    @Test
    void 토큰이_틀리면_401_UNAUTHORIZED() throws Exception {
        expect401(mvc.perform(post("/internal/v1/users/summaries").header(InternalTokenFilter.HEADER, "wrong")
                .contentType(MediaType.APPLICATION_JSON).content(body(aliceId))));
        // 앞부분만 맞거나 더 긴 값도 틀린 토큰이다
        expect401(mvc.perform(post("/internal/v1/users/summaries").header(InternalTokenFilter.HEADER, TOKEN + "x")
                .contentType(MediaType.APPLICATION_JSON).content(body(aliceId))));
        expect401(mvc.perform(post("/internal/v1/users/summaries").header(InternalTokenFilter.HEADER, "")
                .contentType(MediaType.APPLICATION_JSON).content(body(aliceId))));
    }

    @Test
    void 사용자_Access_토큰으로는_부를_수_없다() throws Exception {
        String access = tokenProvider.issueAccess(aliceId).value();

        expect401(mvc.perform(post("/internal/v1/users/summaries").header("Authorization", "Bearer " + access)
                .contentType(MediaType.APPLICATION_JSON).content(body(aliceId))));
    }

    @Test
    void 내부_토큰으로는_앱용_API를_부를_수_없다() throws Exception {
        mvc.perform(get("/v1/me").header(InternalTokenFilter.HEADER, TOKEN))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void 없는_내부_경로도_토큰이_없으면_401이다() throws Exception {
        expect401(mvc.perform(get("/internal/v1/nothing")));
    }

    @Test
    void 맞는_토큰이면_없는_내부_경로는_404다() throws Exception {
        mvc.perform(get("/internal/v1/nothing").header(InternalTokenFilter.HEADER, TOKEN))
                .andExpect(status().isNotFound());
    }

    @Test
    void 실패_응답에_토큰_값이_들어가지_않는다() throws Exception {
        mvc.perform(post("/internal/v1/users/summaries").header(InternalTokenFilter.HEADER, "leak-check-value")
                        .contentType(MediaType.APPLICATION_JSON).content(body(aliceId)))
                .andExpect(content().string(not(containsString("leak-check-value"))))
                .andExpect(content().string(not(containsString(TOKEN))));
    }

    @Test
    void 맞는_토큰이면_깨진_Bearer_헤더가_있어도_통과한다() throws Exception {
        // 내부 체인에는 JWT 처리가 없다
        mvc.perform(post("/internal/v1/users/summaries").header(InternalTokenFilter.HEADER, TOKEN)
                        .header("Authorization", "Bearer broken.token.value")
                        .contentType(MediaType.APPLICATION_JSON).content(body(aliceId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].userId").value(aliceId));
    }

    @Test
    void 맞는_토큰이라도_GET으로_부르면_405다() throws Exception {
        mvc.perform(get("/internal/v1/users/summaries").header(InternalTokenFilter.HEADER, TOKEN))
                .andExpect(status().isMethodNotAllowed());
    }

    // ---------- POST /internal/v1/users/summaries ----------

    @Test
    void 요청한_순서대로_사용자_요약을_준다() throws Exception {
        summaries(body(bobId, aliceId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].userId").value(bobId))
                .andExpect(jsonPath("$[0].nickname").value("밥"))
                .andExpect(jsonPath("$[0].withdrawn").value(false))
                .andExpect(jsonPath("$[1].userId").value(aliceId))
                .andExpect(jsonPath("$[1].nickname").value("앨리스"))
                .andExpect(jsonPath("$[1].profileImageUrl")
                        .value("https://bucket.s3.ap-northeast-2.amazonaws.com/profile/a.jpg"))
                .andExpect(jsonPath("$[1].withdrawn").value(false))
                // 계약의 네 필드만 준다
                .andExpect(jsonPath("$[0].length()").value(4));
    }

    @Test
    void 프로필_사진이_없으면_null이다() throws Exception {
        summaries(body(bobId))
                .andExpect(jsonPath("$[0].profileImageUrl").value((Object) null));
    }

    @Test
    void 없는_사용자는_빼고_같은_ID는_한_번만_준다() throws Exception {
        summaries(body(aliceId, Long.MAX_VALUE, aliceId, bobId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].userId").value(aliceId))
                .andExpect(jsonPath("$[1].userId").value(bobId));
    }

    @Test
    void 빈_배열이면_빈_배열을_준다() throws Exception {
        summaries("{\"userIds\":[]}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void 항상_DB의_최신_값을_준다() throws Exception {
        summaries(body(aliceId)).andExpect(jsonPath("$[0].nickname").value("앨리스"));
        jdbc.update("update users set nickname = ?, nickname_key = ? where id = ?", "새앨리스", "새앨리스", aliceId);
        entityManager.clear(); // 테스트 트랜잭션 하나가 두 요청을 감싸서 생기는 1차 캐시를 비운다. 실제로는 요청마다 새로 읽는다

        summaries(body(aliceId)).andExpect(jsonPath("$[0].nickname").value("새앨리스"));
    }

    @Test
    void 최대_100명까지_받는다() throws Exception {
        summaries(body(LongStream.rangeClosed(1, 100).map(i -> Long.MAX_VALUE - i).toArray()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void 잘못된_요청은_400_INVALID_REQUEST() throws Exception {
        expect400(summaries(body(LongStream.rangeClosed(1, 101).toArray())));
        expect400(summaries("{}"));
        expect400(summaries("{\"userIds\":null}"));
        expect400(summaries("{\"userIds\":[1,null]}"));
        expect400(summaries("{\"userIds\":[\"abc\"]}"));
        expect400(summaries("not json"));
    }

    private ResultActions summaries(String json) throws Exception {
        return mvc.perform(post("/internal/v1/users/summaries").header(InternalTokenFilter.HEADER, TOKEN)
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private static String body(long... ids) {
        return "{\"userIds\":[" + LongStream.of(ids).mapToObj(Long::toString).collect(Collectors.joining(",")) + "]}";
    }

    private static void expect401(ResultActions result) throws Exception {
        result.andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.details").isArray());
    }

    private static void expect400(ResultActions result) throws Exception {
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }
}
