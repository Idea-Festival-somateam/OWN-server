package com.example.own.auth.controller;

import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.auth.repository.EmailCodeStore;
import com.example.own.auth.repository.EmailCodeStore.IssueResult;
import com.example.own.auth.repository.EmailCodeStore.VerifyResult;
import com.example.own.auth.repository.EmailCodeStore.VerifyStatus;
import com.example.own.auth.service.VerificationMailSender;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailSendException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** contracts/api/01-auth.md의 이메일 인증코드 API. Redis와 메일만 가짜로 바꾼다. */
@SpringBootTest
@Transactional
class EmailVerificationControllerTest {

    static final String SEND = "/v1/auth/email-codes";
    static final String VERIFY = "/v1/auth/email-codes/verify";
    static final String KOREAN_TIME = "\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\+09:00";

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcTemplate jdbc;

    @MockitoBean
    EmailCodeStore codeStore;

    @MockitoBean
    VerificationMailSender mailSender;

    MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    void 로그인_없이_코드를_요청하면_200과_만료_재발송_시각을_준다() throws Exception {
        stubIssue(IssueResult.ISSUED);

        send("{\"email\":\"user@example.com\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$.expiresAt").value(matchesPattern(KOREAN_TIME)))
                .andExpect(jsonPath("$.resendAvailableAt").value(matchesPattern(KOREAN_TIME)));
        verify(mailSender).sendCode(eq("user@example.com"), anyString());
    }

    @Test
    void 이미_가입된_이메일은_대소문자가_달라도_409() throws Exception {
        jdbc.update("insert into users (email, nickname, nickname_key) values (?, ?, ?)",
                "user@example.com", "셔틀콕", "셔틀콕");

        expectError(send("{\"email\":\"User@Example.com\"}"), 409, "EMAIL_ALREADY_REGISTERED");
        verifyNoInteractions(codeStore, mailSender);
    }

    @Test
    void 재발송이_이르면_429_CODE_RESEND_TOO_SOON() throws Exception {
        stubIssue(IssueResult.TOO_SOON);

        expectError(send("{\"email\":\"user@example.com\"}"), 429, "CODE_RESEND_TOO_SOON");
    }

    @Test
    void 너무_많이_요청하면_429_RATE_LIMITED() throws Exception {
        stubIssue(IssueResult.RATE_LIMITED);

        expectError(send("{\"email\":\"user@example.com\"}"), 429, "RATE_LIMITED");
    }

    @Test
    void 메일을_보내지_못하면_내부_사정을_숨기고_500() throws Exception {
        stubIssue(IssueResult.ISSUED);
        doThrow(new MailSendException("smtp.gmail.com 연결 실패")).when(mailSender).sendCode(any(), any());

        expectError(send("{\"email\":\"user@example.com\"}"), 500, "INTERNAL_ERROR")
                .andExpect(jsonPath("$.message").value("일시적인 오류가 생겼어요. 잠시 후 다시 시도해 주세요."));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"email\":\"\"}", "{\"email\":\"not-an-email\"}", "not json"})
    void 이메일_형식이_틀리면_400(String body) throws Exception {
        expectError(send(body), 400, "INVALID_REQUEST");
        verifyNoInteractions(codeStore, mailSender);
    }

    @Test
    void 코드가_맞으면_200과_인증_토큰을_준다() throws Exception {
        stubVerify(VerifyStatus.VERIFIED, 0);

        verifyCode("{\"email\":\"user@example.com\",\"code\":\"482913\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$.verificationToken").value(startsWith("evt_")))
                .andExpect(jsonPath("$.expiresAt").value(matchesPattern(KOREAN_TIME)));
    }

    @Test
    void 코드가_틀리면_400과_남은_횟수를_준다() throws Exception {
        stubVerify(VerifyStatus.MISMATCH, 3);

        expectError(verifyCode("{\"email\":\"user@example.com\",\"code\":\"482913\"}"), 400, "CODE_INVALID")
                .andExpect(jsonPath("$.message").value("인증코드가 맞지 않아요. (남은 횟수 3번)"))
                .andExpect(jsonPath("$.details[0].field").value("code"))
                .andExpect(jsonPath("$.details[0].reason").value("MISMATCH"))
                .andExpect(jsonPath("$.details[0].remainingAttempts").value(3));
    }

    @Test
    void 만료와_횟수_초과는_각각_다른_코드로_400() throws Exception {
        stubVerify(VerifyStatus.EXPIRED, 0);
        expectError(verifyCode("{\"email\":\"user@example.com\",\"code\":\"482913\"}"), 400, "CODE_EXPIRED");

        stubVerify(VerifyStatus.ATTEMPTS_EXCEEDED, 0);
        expectError(verifyCode("{\"email\":\"user@example.com\",\"code\":\"482913\"}"), 400, "CODE_ATTEMPTS_EXCEEDED");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"email\":\"user@example.com\"}",
            "{\"email\":\"user@example.com\",\"code\":\"12345\"}",
            "{\"email\":\"user@example.com\",\"code\":\"12345a\"}",
            "{\"code\":\"482913\"}"})
    void 확인_요청의_형식이_틀리면_400이고_틀린_횟수로_세지_않는다(String body) throws Exception {
        expectError(verifyCode(body), 400, "INVALID_REQUEST")
                .andExpect(jsonPath("$.details[0].remainingAttempts").doesNotExist());
        verifyNoInteractions(codeStore);
    }

    private void stubIssue(IssueResult result) {
        when(codeStore.issue(anyString(), anyString(), any())).thenReturn(result);
    }

    private void stubVerify(VerifyStatus status, int remaining) {
        when(codeStore.verify(anyString(), anyString(), anyString(), any()))
                .thenReturn(new VerifyResult(status, remaining));
    }

    private ResultActions send(String body) throws Exception {
        return mockMvc.perform(post(SEND).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions verifyCode(String body) throws Exception {
        return mockMvc.perform(post(VERIFY).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static ResultActions expectError(ResultActions result, int status, String code) throws Exception {
        return result.andExpect(status().is(status))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.details").isArray());
    }
}
