package com.example.own.user.domain;

import java.util.Locale;

/**
 * 닉네임 규칙. 중복 확인, 회원가입, 프로필 수정이 같이 쓴다.
 * 길이와 중복 불가는 PRD BR-14와 contracts/api/00-common.md, 쓸 수 있는 글자와 대소문자 규칙은 2026-12-19 결정이다.
 */
public final class Nicknames {

    /** 한글(자음·모음만 쓴 것도 포함), 영문, 숫자, 밑줄로 2~12자 */
    public static final String PATTERN = "[가-힣ㄱ-ㅎㅏ-ㅣa-zA-Z0-9_]{2,12}";
    public static final int MAX_LENGTH = 12;

    private Nicknames() {
    }

    /** 중복을 비교하는 값. 대소문자만 다르면 같은 닉네임으로 본다. */
    public static String key(String nickname) {
        return nickname.toLowerCase(Locale.ROOT);
    }
}
