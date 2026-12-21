package com.example.own.auth.domain;

import java.time.LocalDate;
import java.time.Period;
import java.util.regex.Pattern;

/** 가입 조건 (PRD BR-13, BR-14). */
public final class SignupPolicy {

    public static final int MIN_AGE = 14;

    // 영문, 숫자, 특수문자를 하나씩은 넣고 그 세 가지로만 8~16자. 공백과 한글은 받지 않는다.
    private static final Pattern PASSWORD =
            Pattern.compile("(?=.*[A-Za-z])(?=.*[0-9])(?=.*\\p{Punct})[A-Za-z0-9\\p{Punct}]{8,16}");

    private SignupPolicy() {
    }

    public static boolean isValidPassword(String password) {
        return PASSWORD.matcher(password).matches();
    }

    /** @param today 한국 날짜 */
    public static boolean isOldEnough(LocalDate birthDate, LocalDate today) {
        return Period.between(birthDate, today).getYears() >= MIN_AGE;
    }
}
