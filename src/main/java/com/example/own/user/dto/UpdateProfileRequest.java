package com.example.own.user.dto;

import com.example.own.user.domain.Nicknames;
import com.example.own.user.domain.User;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 닉네임·자기소개 수정 요청 (contracts/api/02-profile.md의 PATCH /v1/me/profile). 보낸 필드만 바뀐다.
 *
 * @param nickname null이면 바꾸지 않는다. 2~12자, 한글·영문·숫자·밑줄만 (PRD BR-14)
 * @param bio      null이면 바꾸지 않고, 빈 문자열이면 지운다 (2026-12-21 결정). 150자 이하.
 *                 글자 수는 앱(React Native)과 같은 기준인 UTF-16 길이로 센다.
 */
public record UpdateProfileRequest(
        @Pattern(regexp = Nicknames.PATTERN) String nickname,
        @Size(max = User.BIO_MAX_LENGTH) String bio) {
}
