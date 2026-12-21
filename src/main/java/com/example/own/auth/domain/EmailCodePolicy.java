package com.example.own.auth.domain;

import java.time.Duration;

/** 이메일 인증코드 규칙 (PRD BR-14, contracts/api/01-auth.md). */
public final class EmailCodePolicy {

    public static final int CODE_LENGTH = 6;
    public static final Duration CODE_TTL = Duration.ofMinutes(5);
    public static final Duration RESEND_INTERVAL = Duration.ofMinutes(1);
    public static final int MAX_ATTEMPTS = 5;

    /** 인증한 뒤 회원가입까지 남은 시간 */
    public static final Duration VERIFICATION_TTL = Duration.ofMinutes(30);

    /** 요청 속도 제한: 같은 이메일로 1시간에 5번까지 보낸다 (2026-12-19 결정) */
    public static final Duration SEND_WINDOW = Duration.ofHours(1);
    public static final int MAX_SENDS_PER_WINDOW = 5;

    private EmailCodePolicy() {
    }
}
