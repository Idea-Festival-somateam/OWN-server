package com.example.own.club.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** 클럽 이름 규칙 (PRD v2 BR-34) */
class ClubNamesTest {

    @ParameterizedTest
    @ValueSource(strings = {"북구", "북구 셔틀콕", "Own_Club 7", "ㅋㅋ", "가나다라마바사아자차카타파하가나다라마바"})
    void 한글_영문_숫자_밑줄_띄어쓰기로_2자부터_20자까지_된다(String name) {
        assertThat(ClubNames.isValid(ClubNames.trim(name))).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  ", "북", " 북 ", "가나다라마바사아자차카타파하가나다라마바사", "북구!", "북구-셔틀콕", "북구\t셔틀콕",
            "북구\n", "북구🏸", "북구　셔틀콕"})
    void 길이가_벗어나거나_다른_글자가_있으면_안_된다(String name) {
        assertThat(ClubNames.isValid(ClubNames.trim(name))).isFalse();
    }

    @Test
    void 앞뒤_띄어쓰기만_지우고_가운데는_그대로_둔다() {
        assertThat(ClubNames.trim("  북구  셔틀콕 ")).isEqualTo("북구  셔틀콕");
    }

    @Test
    void 띄어쓰기가_아주_많은_이름도_바로_거절한다() {
        String name = "가" + " ".repeat(200_000) + "나";

        assertTimeoutPreemptively(Duration.ofSeconds(2),
                () -> assertThat(ClubNames.isValid(ClubNames.trim(name))).isFalse());
    }

    @Test
    void 영문_대소문자나_띄어쓰기만_다르면_비교하는_값이_같다() {
        assertThat(ClubNames.key("Own Club")).isEqualTo(ClubNames.key("ownclub")).isEqualTo(ClubNames.key("O W N CLUB"));
        assertThat(ClubNames.key("Own_Club")).isNotEqualTo(ClubNames.key("Own Club"));
    }
}
