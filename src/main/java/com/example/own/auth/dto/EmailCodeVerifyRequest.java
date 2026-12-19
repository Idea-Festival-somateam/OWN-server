package com.example.own.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record EmailCodeVerifyRequest(
        @NotBlank @Email @Size(max = 255) String email,
        @NotNull @Pattern(regexp = "[0-9]{6}") String code) {

    /** 인증코드가 로그에 찍히지 않게 한다. */
    @Override
    public String toString() {
        return "EmailCodeVerifyRequest[]";
    }
}
