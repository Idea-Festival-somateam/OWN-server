package com.example.own.auth.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.matchesPattern;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.auth.repository.EmailCodeStore;
import com.example.own.auth.repository.RefreshTokenStore;
import com.example.own.global.config.ClockConfig;
import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.global.security.jwt.JwtTokenProvider.RefreshTokenClaims;
import com.example.own.support.UserRows;
import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** contracts/api/01-auth.md의 회원가입 API. Redis만 가짜로 바꾸고 DB는 진짜로 저장한다. */
@SpringBootTest
@Transactional
class SignupControllerTest {

    static final String KOREAN_TIME = "\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\+09:00";
    static final String VALID = """
            {
              "verificationToken": "evt_test",
              "email": "user@example.com",
              "password": "Own!2026pw",
              "nickname": "셔틀콕",
              "birthDate": "2008-03-15",
              "gender": "FEMALE",
              "agreements": [
                { "termsCode": "SERVICE", "version": 1, "agreed": true },
                { "termsCode": "PRIVACY", "version": 1, "agreed": true }
              ]
            }
            """;

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    JwtDecoder accessDecoder;

    @Autowired
    JwtTokenProvider tokenProvider;

    @MockitoBean
    EmailCodeStore codeStore;

    @MockitoBean
    RefreshTokenStore refreshTokenStore;

    MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        when(codeStore.findVerifiedEmail("evt_test")).thenReturn(Optional.of("user@example.com"));
    }

    @Test
    void 가입하면_201과_로그인_응답을_준다() throws Exception {
        signUp(VALID)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.length()").value(5))
                .andExpect(jsonPath("$.accessTokenExpiresAt").value(matchesPattern(KOREAN_TIME)))
                .andExpect(jsonPath("$.refreshTokenExpiresAt").value(matchesPattern(KOREAN_TIME)))
                .andExpect(jsonPath("$.user.length()").value(4))
                .andExpect(jsonPath("$.user.userId").value(userRow().get("id")))
                .andExpect(jsonPath("$.user.nickname").value("셔틀콕"))
                .andExpect(jsonPath("$.user.profileImageUrl").isEmpty())
                .andExpect(jsonPath("$.user.onboardingCompleted").value(false));
    }

    @Test
    void 받은_토큰은_가입한_사용자의_것이고_Refresh_토큰은_기록된다() throws Exception {
        String body = signUp(VALID).andReturn().getResponse().getContentAsString();
        long userId = ((Number) userRow().get("id")).longValue();

        String accessToken = JsonPath.read(body, "$.accessToken");
        RefreshTokenClaims refresh = tokenProvider.parseRefresh(JsonPath.read(body, "$.refreshToken"));

        assertThat(accessDecoder.decode(accessToken).getSubject()).isEqualTo(String.valueOf(userId));
        assertThat(refresh.userId()).isEqualTo(userId);
        verify(refreshTokenStore).saveNewFamily(
                eq(userId), eq(refresh.jti()), eq(refresh.familyId()), any(), eq(refresh.expiresAt()));
    }

    @Test
    void 회원은_비밀번호를_해시로_저장하고_공개_설정은_모두_공개다() throws Exception {
        signUp(VALID.replace("user@example.com", "User@Example.com").replace("셔틀콕", "Own_셔틀"));

        Map<String, Object> user = userRow();
        assertThat(user.get("email")).isEqualTo("user@example.com");
        assertThat(user.get("nickname")).isEqualTo("Own_셔틀");
        assertThat(user.get("nickname_key")).isEqualTo("own_셔틀");
        assertThat(user.get("gender")).hasToString("FEMALE");
        assertThat(user.get("birth_date")).hasToString("2008-03-15");
        assertThat(user).containsEntry("gender_public", true)
                .containsEntry("age_public", true).containsEntry("region_public", true);
        String hash = (String) user.get("password_hash");
        assertThat(hash).startsWith("{bcrypt}").doesNotContain("Own!2026pw");
        assertThat(passwordEncoder.matches("Own!2026pw", hash)).isTrue();
    }

    @Test
    void 동의한_약관의_버전과_시각을_기록한다() throws Exception {
        signUp(VALID);

        assertThat(jdbc.queryForList("select terms_code, version from terms_agreements order by terms_code"))
                .containsExactly(Map.of("terms_code", "PRIVACY", "version", 1),
                        Map.of("terms_code", "SERVICE", "version", 1));
        assertThat(jdbc.queryForObject("select count(*) from terms_agreements where agreed_at is null", Long.class)).isZero();
    }

    @Test
    void 가입에_성공하면_인증_토큰을_지운다() throws Exception {
        signUp(VALID);

        verify(codeStore).deleteVerification("evt_test");
    }

    @Test
    void 이메일_인증을_안_했거나_다른_이메일로_인증했으면_EMAIL_NOT_VERIFIED() throws Exception {
        expectRejected(VALID.replace("evt_test", "evt_wrong"), 400, "EMAIL_NOT_VERIFIED");
        expectRejected(VALID.replace("user@example.com", "other@example.com"), 400, "EMAIL_NOT_VERIFIED");
    }

    @Test
    void 이미_가입된_이메일이면_EMAIL_ALREADY_REGISTERED() throws Exception {
        UserRows.insert(jdbc, "user@example.com", "다른사람");

        expectError(signUp(VALID), 409, "EMAIL_ALREADY_REGISTERED");
    }

    @Test
    void 대소문자만_다른_닉네임이_있으면_NICKNAME_DUPLICATED이고_인증_토큰은_남긴다() throws Exception {
        UserRows.insert(jdbc, "other@example.com", "OWN");

        expectError(signUp(VALID.replace("셔틀콕", "own")), 409, "NICKNAME_DUPLICATED");

        verify(codeStore, never()).deleteVerification(anyString());
    }

    @Test
    void 비밀번호_규칙에_맞지_않으면_PASSWORD_POLICY_VIOLATION() throws Exception {
        expectRejected(VALID.replace("Own!2026pw", "password"), 400, "PASSWORD_POLICY_VIOLATION");
    }

    @Test
    void 만_14세_미만이면_UNDER_AGE() throws Exception {
        LocalDate tooYoung = LocalDate.now(ClockConfig.SEOUL).minusYears(14).plusDays(2);

        expectRejected(VALID.replace("2008-03-15", tooYoung.toString()), 400, "UNDER_AGE");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "\"PRIVACY\", \"version\": 1, \"agreed\": true | \"PRIVACY\", \"version\": 1, \"agreed\": false",
            "\"PRIVACY\", \"version\": 1 | \"PRIVACY\", \"version\": 2",
            "\"PRIVACY\" | \"MARKETING\""})
    void 필수_약관에_동의하지_않았거나_버전이_다르면_REQUIRED_TERMS_NOT_AGREED(String from, String to) throws Exception {
        assertThat(VALID).contains(from);

        expectRejected(VALID.replace(from, to), 400, "REQUIRED_TERMS_NOT_AGREED");
    }

    @ParameterizedTest
    @ValueSource(strings = {"verificationToken", "email", "password", "nickname", "birthDate", "gender", "agreements"})
    void 필수값이_하나라도_없으면_INVALID_REQUEST(String field) throws Exception {
        expectRejected(VALID.replace("\"" + field + "\"", "\"unknown\""), 400, "INVALID_REQUEST");
    }

    @ParameterizedTest
    @CsvSource({"user@example.com, not-an-email", "셔틀콕, 셔틀 콕", "2008-03-15, 2008-02-30", "FEMALE, OTHER"})
    void 형식이_틀리면_INVALID_REQUEST(String from, String to) throws Exception {
        expectRejected(VALID.replace(from, to), 400, "INVALID_REQUEST");
    }

    @Test
    void 토큰을_기록하지_못하면_500이고_이미_만든_회원은_남는다() throws Exception {
        doThrow(new QueryTimeoutException("redis")).when(refreshTokenStore)
                .saveNewFamily(anyLong(), anyString(), anyString(), any(), any());

        expectError(signUp(VALID), 500, "INTERNAL_ERROR");

        assertThat(userRow()).containsEntry("email", "user@example.com");
    }

    private void expectRejected(String body, int status, String code) throws Exception {
        expectError(signUp(body), status, code);
        assertThat(jdbc.queryForObject("select count(*) from users", Long.class)).isZero();
        verifyNoInteractions(refreshTokenStore);
    }

    private static ResultActions expectError(ResultActions result, int status, String code) throws Exception {
        return result.andExpect(status().is(status))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.details").isArray());
    }

    private ResultActions signUp(String body) throws Exception {
        return mockMvc.perform(post("/v1/auth/signup").contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private Map<String, Object> userRow() {
        return jdbc.queryForMap("select * from users");
    }
}
