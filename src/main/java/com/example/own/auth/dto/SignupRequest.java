package com.example.own.auth.dto;

import com.example.own.user.domain.Nicknames;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** @param password 규칙에 맞지 않으면 PASSWORD_POLICY_VIOLATION을 주려고 서비스에서 확인한다 */
public record SignupRequest(
        @NotNull String password,
        @NotNull @Pattern(regexp = Nicknames.PATTERN) String nickname) {

    /** 비밀번호가 로그에 찍히지 않게 한다. */
    @Override
    public String toString() {
        return "SignupRequest[]";
    }
}
