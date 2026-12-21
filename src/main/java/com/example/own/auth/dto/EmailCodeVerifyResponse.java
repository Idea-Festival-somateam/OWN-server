package com.example.own.auth.dto;

import java.time.OffsetDateTime;

/** @param verificationToken 회원가입 요청에 그대로 넣는 값 */
public record EmailCodeVerifyResponse(String verificationToken, OffsetDateTime expiresAt) {

    /** 인증 토큰이 로그에 찍히지 않게 한다. */
    @Override
    public String toString() {
        return "EmailCodeVerifyResponse[expiresAt=" + expiresAt + "]";
    }
}
