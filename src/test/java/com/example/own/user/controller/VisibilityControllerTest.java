package com.example.own.user.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.support.UserRows;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** contracts/api/02-profile.md의 PATCH /v1/me/visibility (PRD FR-PROF-05, BR-16). */
@SpringBootTest
@Transactional
class VisibilityControllerTest {

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    JwtTokenProvider tokenProvider;

    MockMvc mockMvc;
    long userId;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        userId = UserRows.insert(jdbc, "me@example.com", "Banana");
    }

    @Test
    void 처음에는_셋_다_공개다() {
        assertThat(row()).containsEntry("gender_public", true)
                .containsEntry("age_public", true)
                .containsEntry("region_public", true);
    }

    @Test
    void 셋을_바꾸면_200과_바뀐_공개_설정만_준다() throws Exception {
        update("{\"genderPublic\":false,\"agePublic\":true,\"regionPublic\":false}")
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        { "genderPublic": false, "agePublic": true, "regionPublic": false }
                        """, JsonCompareMode.STRICT));

        assertThat(row()).containsEntry("gender_public", false)
                .containsEntry("age_public", true)
                .containsEntry("region_public", false);
    }

    @Test
    void 보낸_필드만_바뀐다() throws Exception {
        update("{\"agePublic\":false}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.genderPublic").value(true))
                .andExpect(jsonPath("$.agePublic").value(false))
                .andExpect(jsonPath("$.regionPublic").value(true));
    }

    @Test
    void null이나_빈_객체는_아무것도_바꾸지_않는다() throws Exception {
        jdbc.update("update users set gender_public = false where id = ?", userId);

        update("{\"genderPublic\":null}").andExpect(status().isOk()).andExpect(jsonPath("$.genderPublic").value(false));
        update("{}").andExpect(status().isOk()).andExpect(jsonPath("$.genderPublic").value(false));
    }

    @Test
    void 다시_공개로_되돌릴_수_있다() throws Exception {
        jdbc.update("update users set region_public = false where id = ?", userId);

        update("{\"regionPublic\":true}").andExpect(status().isOk()).andExpect(jsonPath("$.regionPublic").value(true));
        assertThat(row()).containsEntry("region_public", true);
    }

    @Test
    void 바꾼_뒤_GET_me에도_반영된다() throws Exception {
        update("{\"genderPublic\":false}").andExpect(status().isOk());

        mockMvc.perform(get("/v1/me")
                        .header("Authorization", bearer()))
                .andExpect(jsonPath("$.visibility.genderPublic").value(false));
    }

    @Test
    void 본문의_userId는_무시하고_토큰의_회원만_바꾼다() throws Exception {
        long other = UserRows.insert(jdbc, "other@example.com", "다른사람");

        update("{\"userId\":" + other + ",\"genderPublic\":false}").andExpect(status().isOk());

        assertThat(jdbc.queryForObject("select gender_public from users where id = ?", Boolean.class, other)).isTrue();
        assertThat(row()).containsEntry("gender_public", false);
    }

    @Test
    void 참_거짓이_아니거나_JSON이_깨지면_400_INVALID_REQUEST() throws Exception {
        update("{\"genderPublic\":\"maybe\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        update("{genderPublic:").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    void 토큰이_없으면_401_UNAUTHORIZED() throws Exception {
        mockMvc.perform(patch("/v1/me/visibility").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"genderPublic\":false}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        assertThat(row()).containsEntry("gender_public", true);
    }

    private ResultActions update(String body) throws Exception {
        return mockMvc.perform(patch("/v1/me/visibility")
                .header("Authorization", bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private String bearer() {
        return "Bearer " + tokenProvider.issueAccess(userId).value();
    }

    private Map<String, Object> row() {
        return jdbc.queryForMap("select gender_public, age_public, region_public from users where id = ?", userId);
    }
}
