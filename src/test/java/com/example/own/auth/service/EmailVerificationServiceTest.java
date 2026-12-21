package com.example.own.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.example.own.auth.dto.EmailCodeResponse;
import com.example.own.auth.dto.EmailCodeVerifyResponse;
import com.example.own.auth.repository.EmailCodeStore;
import com.example.own.auth.repository.EmailCodeStore.IssueResult;
import com.example.own.auth.repository.EmailCodeStore.VerifyResult;
import com.example.own.auth.repository.EmailCodeStore.VerifyStatus;
import com.example.own.global.config.ClockConfig;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.global.error.ErrorResponse;
import com.example.own.user.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mail.MailSendException;

/** 이메일 인증 규칙 (PRD BR-14). Redis 안에서 세는 횟수·간격은 EmailCodeStoreRedisTest가 확인한다. */
class EmailVerificationServiceTest {

    static final String EMAIL = "user@example.com";
    static final Instant NOW = Instant.parse("2026-12-02T14:05:00Z"); // 한국 시간 23:05

    UserRepository userRepository = mock(UserRepository.class);
    EmailCodeStore codeStore = mock(EmailCodeStore.class);
    VerificationMailSender mailSender = mock(VerificationMailSender.class);
    VerificationSecrets secrets = mock(VerificationSecrets.class);

    EmailVerificationService service;

    @BeforeEach
    void setUp() {
        // 초 아래 값은 잘려야 한다
        Clock clock = Clock.fixed(NOW.plusMillis(789), ClockConfig.SEOUL);
        service = new EmailVerificationService(userRepository, codeStore, mailSender, secrets, clock);
        when(secrets.newCode()).thenReturn("048291");
        when(secrets.newVerificationToken()).thenReturn("evt_test");
    }

    @Test
    void 코드를_저장하고_메일로_보낸_뒤_만료와_재발송_시각을_한국_시간으로_준다() {
        when(codeStore.issue(EMAIL, "048291", NOW)).thenReturn(IssueResult.ISSUED);

        EmailCodeResponse response = service.sendCode(EMAIL);

        verify(mailSender).sendCode(EMAIL, "048291");
        assertThat(response.expiresAt()).hasToString("2026-12-02T23:10+09:00");
        assertThat(response.resendAvailableAt()).hasToString("2026-12-02T23:06+09:00");
    }

    @Test
    void 이메일은_소문자로_바꿔서_확인하고_저장한다() {
        when(codeStore.issue(EMAIL, "048291", NOW)).thenReturn(IssueResult.ISSUED);

        service.sendCode("User@Example.COM");

        verify(userRepository).existsByEmail(EMAIL);
        verify(codeStore).issue(EMAIL, "048291", NOW);
    }

    @Test
    void 이미_가입된_이메일이면_코드를_만들지_않는다() {
        when(userRepository.existsByEmail(EMAIL)).thenReturn(true);

        expectError(() -> service.sendCode(EMAIL), ErrorCode.EMAIL_ALREADY_REGISTERED);

        verifyNoInteractions(codeStore, mailSender);
    }

    @Test
    void 재발송이_1분_안이면_메일을_보내지_않는다() {
        when(codeStore.issue(EMAIL, "048291", NOW)).thenReturn(IssueResult.TOO_SOON);

        expectError(() -> service.sendCode(EMAIL), ErrorCode.CODE_RESEND_TOO_SOON);

        verifyNoInteractions(mailSender);
    }

    @Test
    void 한_시간에_보낼_수_있는_횟수를_넘으면_메일을_보내지_않는다() {
        when(codeStore.issue(EMAIL, "048291", NOW)).thenReturn(IssueResult.RATE_LIMITED);

        expectError(() -> service.sendCode(EMAIL), ErrorCode.RATE_LIMITED);

        verifyNoInteractions(mailSender);
    }

    @Test
    void 메일을_보내지_못하면_저장한_코드를_되돌려서_바로_다시_요청할_수_있다() {
        when(codeStore.issue(EMAIL, "048291", NOW)).thenReturn(IssueResult.ISSUED);
        MailSendException failure = new MailSendException("SMTP 연결 실패");
        doThrow(failure).when(mailSender).sendCode(EMAIL, "048291");

        assertThatThrownBy(() -> service.sendCode(EMAIL)).isSameAs(failure);

        verify(codeStore).cancelIssue(EMAIL, "048291", NOW);
    }

    @Test
    void 메일을_보냈으면_되돌리지_않는다() {
        when(codeStore.issue(EMAIL, "048291", NOW)).thenReturn(IssueResult.ISSUED);

        service.sendCode(EMAIL);

        verify(codeStore, never()).cancelIssue(any(), any(), any());
    }

    @Test
    void 코드가_맞으면_30분_동안_쓸_수_있는_인증_토큰을_준다() {
        stubVerify(VerifyStatus.VERIFIED, 0);

        EmailCodeVerifyResponse response = service.verifyCode("User@Example.com", "048291");

        assertThat(response.verificationToken()).isEqualTo("evt_test");
        assertThat(response.expiresAt()).hasToString("2026-12-02T23:35+09:00");
    }

    @Test
    void 코드가_틀리면_남은_횟수를_문구와_details에_담는다() {
        stubVerify(VerifyStatus.MISMATCH, 3);

        BusinessException e = catchThrowableOfType(BusinessException.class,
                () -> service.verifyCode(EMAIL, "048291"));

        assertThat(e.errorCode()).isEqualTo(ErrorCode.CODE_INVALID);
        assertThat(e.userMessage()).isEqualTo("인증코드가 맞지 않아요. (남은 횟수 3번)");
        assertThat(e.details()).containsExactly(new ErrorResponse.Detail("code", "MISMATCH", 3));
    }

    @Test
    void 코드가_만료됐거나_없으면_CODE_EXPIRED() {
        stubVerify(VerifyStatus.EXPIRED, 0);

        expectError(() -> service.verifyCode(EMAIL, "048291"), ErrorCode.CODE_EXPIRED);
    }

    @Test
    void 다섯_번_틀렸으면_CODE_ATTEMPTS_EXCEEDED() {
        stubVerify(VerifyStatus.ATTEMPTS_EXCEEDED, 0);

        expectError(() -> service.verifyCode(EMAIL, "048291"), ErrorCode.CODE_ATTEMPTS_EXCEEDED);
    }

    private void stubVerify(VerifyStatus status, int remaining) {
        when(codeStore.verify(eq(EMAIL), eq("048291"), eq("evt_test"), eq(NOW)))
                .thenReturn(new VerifyResult(status, remaining));
    }

    private static void expectError(Runnable call, ErrorCode expected) {
        BusinessException e = catchThrowableOfType(BusinessException.class, call::run);
        assertThat(e).isNotNull();
        assertThat(e.errorCode()).isEqualTo(expected);
    }
}
