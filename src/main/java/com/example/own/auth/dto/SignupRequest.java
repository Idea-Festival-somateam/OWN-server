package com.example.own.auth.dto;

import com.example.own.user.domain.Nicknames;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.List;

/** @param password 규칙에 맞지 않으면 PASSWORD_POLICY_VIOLATION을 주려고 서비스에서 확인한다 */
public record SignupRequest(
        @NotNull String password,
        @NotNull @Pattern(regexp = Nicknames.PATTERN) String nickname,
        @NotNull List<@NotNull @Valid Agreement> agreements) {

    public record Agreement(@NotBlank String termsCode, @NotNull Integer version, @NotNull Boolean agreed) {
    }

    /** 비밀번호가 로그에 찍히지 않게 한다. */
    @Override
    public String toString() {
        return "SignupRequest[]";
    }
}
