package com.example.own.auth.domain;

import java.util.Locale;

/** 이메일은 대소문자를 구분하지 않는다. 저장·비교하기 전에 항상 같은 모양으로 바꾼다. */
public final class EmailAddresses {

    private EmailAddresses() {
    }

    public static String normalize(String email) {
        return email.toLowerCase(Locale.ROOT);
    }
}
