package com.example.own.auth.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SignupPolicyTest {

    @ParameterizedTest
    @ValueSource(strings = {"Own!2026", "Own!2026pw", "a1!a1!a1!a1!a1!a", "own_2026", "1234567a~"})
    void 영문_숫자_특수문자를_모두_넣은_8자에서_16자는_된다(String password) {
        assertThat(SignupPolicy.isValidPassword(password)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "Own!202", "a1!a1!a1!a1!a1!a1", "Own12026", "!!!!2026", "Own!!!!!", "Own! 2026", "오운!2026a", "Own!2026\n"})
    void 길이가_벗어나거나_한_종류가_빠지거나_공백_한글이_있으면_안_된다(String password) {
        assertThat(SignupPolicy.isValidPassword(password)).isFalse();
    }

    @Test
    void 만_14세가_되는_생일부터_가입할_수_있다() {
        LocalDate birthDate = LocalDate.of(2012, 12, 19);

        assertThat(SignupPolicy.isOldEnough(birthDate, LocalDate.of(2026, 12, 18))).isFalse();
        assertThat(SignupPolicy.isOldEnough(birthDate, LocalDate.of(2026, 12, 19))).isTrue();
    }

    @Test
    void 태어난_날이_오늘보다_뒤면_안_된다() {
        assertThat(SignupPolicy.isOldEnough(LocalDate.of(2050, 1, 1), LocalDate.of(2026, 12, 19))).isFalse();
    }
}
