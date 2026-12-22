package com.example.own.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginRequest(@NotBlank @Size(max = 30) String nickname, @NotBlank String password) {

    /** 비밀번호가 로그에 찍히지 않게 한다. */
    @Override
    public String toString() {
        return "LoginRequest[]";
    }
}
