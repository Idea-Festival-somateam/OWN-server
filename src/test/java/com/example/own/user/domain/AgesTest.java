package com.example.own.user.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** 만 나이와 10살 단위 나이대 (2026-12-21 결정: 프로필 나이대는 오늘 기준 만 나이). */
class AgesTest {

    @ParameterizedTest
    @CsvSource({
            "2006-12-21, 2026-12-21, 20, 20",  // 생일 당일부터 한 살 더한다
            "2006-12-22, 2026-12-21, 19, 10",  // 생일 하루 전은 아직 19세
            "2012-12-21, 2026-12-21, 14, 10",  // 가입할 수 있는 가장 어린 나이
            "1996-12-22, 2026-12-21, 29, 20",
            "1996-12-21, 2026-12-21, 30, 30",
            "1926-12-21, 2026-12-21, 100, 100"
    })
    void 만_나이와_나이대(LocalDate birth, LocalDate today, int age, int group) {
        assertThat(Ages.fullAge(birth, today)).isEqualTo(age);
        assertThat(Ages.ageGroup(birth, today)).isEqualTo(group);
    }

    @Test
    void 연도가_바뀌어도_생일_전이면_나이가_그대로다() {
        // 연 나이라면 2027-01-01에 21이 되지만 만 나이는 생일(12-31) 전이라 19
        assertThat(Ages.fullAge(LocalDate.of(2007, 12, 31), LocalDate.of(2027, 1, 1))).isEqualTo(19);
    }
}
