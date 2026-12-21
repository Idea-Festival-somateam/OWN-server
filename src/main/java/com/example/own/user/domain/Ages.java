package com.example.own.user.domain;

import java.time.LocalDate;
import java.time.Period;

/**
 * 나이 계산. 프로필의 나이대(ageGroup)는 오늘(서울) 기준 만 나이를 10살 단위로 내린 값이다 (2026-12-21 결정).
 * 참가 조건의 나이(BR-02)는 모임 날짜 기준 만 나이라서 기준 날짜만 다르고 계산은 같다.
 */
public final class Ages {

    private Ages() {
    }

    /** 만 나이. 생일 당일부터 한 살 더한다. */
    public static int fullAge(LocalDate birthDate, LocalDate on) {
        return Period.between(birthDate, on).getYears();
    }

    /** 10살 단위 나이대. 예: 19세 → 10, 20세 → 20 (contracts/api/00-common.md UserPublic) */
    public static int ageGroup(LocalDate birthDate, LocalDate on) {
        return fullAge(birthDate, on) / 10 * 10;
    }
}
