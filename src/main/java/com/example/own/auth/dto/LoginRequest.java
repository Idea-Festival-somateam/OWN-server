package com.example.own.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginRequest(@NotBlank @Email @Size(max = 255) String email, @NotBlank String password) {

    /** 비밀번호가 로그에 찍히지 않게 한다. */
    @Override
    public String toString() {
        return "LoginRequest[]";
    }
}
