package com.example.own.auth.service;

import com.example.own.auth.domain.EmailAddresses;
import com.example.own.auth.domain.EmailCodePolicy;
import com.example.own.auth.dto.EmailCodeResponse;
import com.example.own.auth.dto.EmailCodeVerifyResponse;
import com.example.own.auth.repository.EmailCodeStore;
import com.example.own.auth.repository.EmailCodeStore.VerifyResult;
import com.example.own.global.config.ClockConfig;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.global.error.ErrorResponse;
import com.example.own.user.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * 회원가입 전 이메일 인증 (PRD FR-AUTH-02, BR-14).
 * 메일 발송을 기다리는 동안 DB 연결을 잡지 않도록 트랜잭션을 걸지 않는다.
 */
@Service
public class EmailVerificationService {

    private final UserRepository userRepository;
    private final EmailCodeStore codeStore;
    private final VerificationMailSender mailSender;
    private final VerificationSecrets secrets;
    private final Clock clock;

    public EmailVerificationService(UserRepository userRepository, EmailCodeStore codeStore,
                                    VerificationMailSender mailSender, VerificationSecrets secrets, Clock clock) {
        this.userRepository = userRepository;
        this.codeStore = codeStore;
        this.mailSender = mailSender;
        this.secrets = secrets;
        this.clock = clock;
    }

    public EmailCodeResponse sendCode(String rawEmail) {
        String email = EmailAddresses.normalize(rawEmail);
        if (userRepository.existsByEmail(email)) {
            throw new BusinessException(ErrorCode.EMAIL_ALREADY_REGISTERED);
        }

        Instant now = now();
        String code = secrets.newCode();
        switch (codeStore.issue(email, code, now)) {
            case TOO_SOON -> throw new BusinessException(ErrorCode.CODE_RESEND_TOO_SOON);
            case RATE_LIMITED -> throw new BusinessException(ErrorCode.RATE_LIMITED);
            case ISSUED -> sendMail(email, code, now);
        }
        return new EmailCodeResponse(
                toSeoul(now.plus(EmailCodePolicy.CODE_TTL)),
                toSeoul(now.plus(EmailCodePolicy.RESEND_INTERVAL)));
    }

    public EmailCodeVerifyResponse verifyCode(String rawEmail, String code) {
        String email = EmailAddresses.normalize(rawEmail);
        Instant now = now();
        String verificationToken = secrets.newVerificationToken();

        VerifyResult result = codeStore.verify(email, code, verificationToken, now);
        return switch (result.status()) {
            case VERIFIED -> new EmailCodeVerifyResponse(
                    verificationToken, toSeoul(now.plus(EmailCodePolicy.VERIFICATION_TTL)));
            case MISMATCH -> throw mismatch(result.remainingAttempts());
            case EXPIRED -> throw new BusinessException(ErrorCode.CODE_EXPIRED);
            case ATTEMPTS_EXCEEDED -> throw new BusinessException(ErrorCode.CODE_ATTEMPTS_EXCEEDED);
        };
    }

    private void sendMail(String email, String code, Instant issuedAt) {
        try {
            mailSender.sendCode(email, code);
        } catch (RuntimeException e) {
            try {
                codeStore.cancelIssue(email, code, issuedAt);
            } catch (RuntimeException cancelFailure) {
                e.addSuppressed(cancelFailure);
            }
            throw e;
        }
    }

    private static BusinessException mismatch(int remainingAttempts) {
        return new BusinessException(
                ErrorCode.CODE_INVALID,
                ErrorCode.CODE_INVALID.message() + " (남은 횟수 " + remainingAttempts + "번)",
                List.of(new ErrorResponse.Detail("code", "MISMATCH", remainingAttempts)));
    }

    /** 응답과 저장에 같은 값을 쓰려고 초 단위로 자른다. */
    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.SECONDS);
    }

    private static OffsetDateTime toSeoul(Instant instant) {
        return instant.atZone(ClockConfig.SEOUL).toOffsetDateTime();
    }
}
