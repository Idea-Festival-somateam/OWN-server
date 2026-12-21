package com.example.own.auth.dto;

import jakarta.validation.constraints.NotBlank;

public record RefreshTokenRequest(@NotBlank String refreshToken) {

    /** 토큰이 로그에 찍히지 않게 한다. */
    @Override
    public String toString() {
        return "RefreshTokenRequest[]";
    }
}
