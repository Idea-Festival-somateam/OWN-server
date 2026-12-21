package com.example.own.user.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.support.UserRows;
import com.example.own.user.repository.UserRepository;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** contracts/api/02-profile.md의 PATCH /v1/me/profile (PRD FR-PROF-02, BR-14). */
@SpringBootTest
@Transactional
class ProfileUpdateControllerTest {

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    JwtTokenProvider tokenProvider;

    @MockitoSpyBean
    UserRepository userRepository;

    MockMvc mockMvc;
    long userId;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        userId = UserRows.insert(jdbc, "me@example.com", "Banana");
    }

    @Test
    void 닉네임과_자기소개를_바꾸면_200과_바뀐_내_정보를_준다() throws Exception {
        update("{\"nickname\":\"셔틀콕왕\",\"bio\":\"주말마다 칩니다\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(userId))
                .andExpect(jsonPath("$.email").value("me@example.com"))
                .andExpect(jsonPath("$.nickname").value("셔틀콕왕"))
                .andExpect(jsonPath("$.bio").value("주말마다 칩니다"))
                .andExpect(jsonPath("$.visibility.genderPublic").value(true))
                .andExpect(jsonPath("$.regions").isArray())
                .andExpect(jsonPath("$.onboardingCompleted").value(false));

        assertThat(row()).containsEntry("nickname", "셔틀콕왕")
                .containsEntry("nickname_key", "셔틀콕왕")
                .containsEntry("bio", "주말마다 칩니다");
    }

    @Test
    void 닉네임만_보내면_자기소개는_그대로다() throws Exception {
        jdbc.update("update users set bio = '원래 소개' where id = ?", userId);

        update("{\"nickname\":\"새이름\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nickname").value("새이름"))
                .andExpect(jsonPath("$.bio").value("원래 소개"));
    }

    @Test
    void 자기소개만_보내면_닉네임은_그대로다() throws Exception {
        update("{\"bio\":\"새 소개\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nickname").value("Banana"))
                .andExpect(jsonPath("$.bio").value("새 소개"));
    }

    @Test
    void 자기소개에_빈_문자열을_보내면_지운다() throws Exception {
        jdbc.update("update users set bio = '원래 소개' where id = ?", userId);

        update("{\"bio\":\"\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bio").isEmpty());

        assertThat(row().get("bio")).isNull();
    }

    @Test
    void 자기소개에_null을_보내면_바꾸지_않는다() throws Exception {
        jdbc.update("update users set bio = '원래 소개' where id = ?", userId);

        update("{\"nickname\":null,\"bio\":null}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nickname").value("Banana"))
                .andExpect(jsonPath("$.bio").value("원래 소개"));
    }

    @Test
    void 빈_객체를_보내면_아무것도_바뀌지_않는다() throws Exception {
        update("{}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nickname").value("Banana"))
                .andExpect(jsonPath("$.bio").isEmpty());
    }

    @Test
    void 다른_회원이_쓰는_닉네임은_대소문자만_달라도_409_NICKNAME_DUPLICATED() throws Exception {
        UserRows.insert(jdbc, "other@example.com", "OWN");

        expectError(update("{\"nickname\":\"own\"}"), 409, "NICKNAME_DUPLICATED");
        assertThat(row()).containsEntry("nickname", "Banana");
    }

    @Test
    void 자기_닉네임의_대소문자만_바꾸는_것은_된다() throws Exception {
        update("{\"nickname\":\"banana\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nickname").value("banana"));

        assertThat(row()).containsEntry("nickname", "banana").containsEntry("nickname_key", "banana");
    }

    @Test
    void 지금_닉네임을_그대로_보내도_된다() throws Exception {
        update("{\"nickname\":\"Banana\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nickname").value("Banana"));
    }

    @Test
    void 중복_확인을_통과한_뒤_다른_사람이_먼저_저장했으면_DB_제약으로_409_NICKNAME_DUPLICATED() throws Exception {
        // 같은 닉네임으로 동시에 바꾸는 상황: 중복 확인은 통과했지만 그 사이 다른 회원이 저장했다
        UserRows.insert(jdbc, "other@example.com", "동시닉네임");
        doReturn(false).when(userRepository).existsByNicknameKey(anyString());

        expectError(update("{\"nickname\":\"동시닉네임\"}"), 409, "NICKNAME_DUPLICATED");
    }

    @Test
    void 바꾸는_사이에_따로_저장된_사진_주소와_공개_설정을_되돌리지_않는다() throws Exception {
        // 회원을 읽은 뒤 저장하기 전에 사진 올리기·공개 설정 변경이 먼저 저장되는 상황
        doAnswer(invocation -> {
            jdbc.update("update users set profile_image_url = 'https://s3/new.jpg', gender_public = false where id = ?",
                    userId);
            return false;
        }).when(userRepository).existsByNicknameKey(anyString());

        update("{\"nickname\":\"새이름\",\"bio\":\"소개\"}").andExpect(status().isOk());

        Map<String, Object> saved = jdbc.queryForMap(
                "select nickname, profile_image_url, gender_public from users where id = ?", userId);
        assertThat(saved).containsEntry("nickname", "새이름")
                .containsEntry("profile_image_url", "https://s3/new.jpg")
                .containsEntry("gender_public", false);
    }

    @Test
    void 자기소개_길이는_UTF16으로_센다() throws Exception {
        // 이모지 하나는 UTF-16으로 2자다. 75개면 150자라 되고, 한 글자 더하면 151자라 400이다.
        update("{\"bio\":\"" + "😀".repeat(75) + "\"}").andExpect(status().isOk());
        expectError(update("{\"bio\":\"" + "😀".repeat(75) + "a\"}"), 400, "INVALID_REQUEST");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "a", "열세글자닉네임입니다길어요", "공 백", "nick-name", "이모지😀"})
    void 닉네임_형식이_틀리면_400_INVALID_REQUEST(String nickname) throws Exception {
        expectError(update("{\"nickname\":\"" + nickname + "\"}"), 400, "INVALID_REQUEST")
                .andExpect(jsonPath("$.details[0].field").value("nickname"));
    }

    @Test
    void 자기소개는_150자까지_된다() throws Exception {
        update("{\"bio\":\"" + "가".repeat(150) + "\"}").andExpect(status().isOk());
    }

    @Test
    void 자기소개가_150자를_넘으면_400_INVALID_REQUEST() throws Exception {
        expectError(update("{\"bio\":\"" + "가".repeat(151) + "\"}"), 400, "INVALID_REQUEST")
                .andExpect(jsonPath("$.details[0].field").value("bio"));
        assertThat(row().get("bio")).isNull();
    }

    @Test
    void 본문의_userId는_무시하고_토큰의_회원만_바꾼다() throws Exception {
        long other = UserRows.insert(jdbc, "other@example.com", "다른사람");

        update("{\"userId\":" + other + ",\"nickname\":\"바뀐이름\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(userId));

        assertThat(jdbc.queryForObject("select nickname from users where id = ?", String.class, other))
                .isEqualTo("다른사람");
        assertThat(row()).containsEntry("nickname", "바뀐이름");
    }

    @Test
    void JSON이_아니면_400_INVALID_REQUEST() throws Exception {
        expectError(update("{nickname:"), 400, "INVALID_REQUEST");
    }

    @Test
    void 토큰이_없으면_401_UNAUTHORIZED() throws Exception {
        expectError(mockMvc.perform(patch("/v1/me/profile")
                .contentType(MediaType.APPLICATION_JSON).content("{\"nickname\":\"새이름\"}")), 401, "UNAUTHORIZED");
        assertThat(row()).containsEntry("nickname", "Banana");
    }

    private ResultActions update(String body) throws Exception {
        return mockMvc.perform(patch("/v1/me/profile")
                .header("Authorization", "Bearer " + tokenProvider.issueAccess(userId).value())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private Map<String, Object> row() {
        return jdbc.queryForMap("select nickname, nickname_key, bio from users where id = ?", userId);
    }

    private static ResultActions expectError(ResultActions result, int status, String code) throws Exception {
        return result.andExpect(status().is(status))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.details").isArray());
    }
}
