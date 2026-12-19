package com.example.own.user.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class NicknamesTest {

    @ParameterizedTest
    @ValueSource(strings = {"셔틀", "셔틀콕_07", "Own", "ㅋㅋ", "__", "123456789012", "가나다라마바사아자차카타"})
    void 한글_영문_숫자_밑줄로_2자에서_12자까지_쓸_수_있다(String nickname) {
        assertThat(nickname).matches(Nicknames.PATTERN);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "셔", "1234567890123", "셔틀 콕", " 셔틀콕", "셔틀콕!", "셔틀-콕", "셔틀🏸", "셔틀콕\n"})
    void 길이가_벗어나거나_공백_특수문자_이모지가_있으면_쓸_수_없다(String nickname) {
        assertThat(nickname).doesNotMatch(Nicknames.PATTERN);
    }

    @Test
    void 대소문자만_다르면_비교하는_값이_같다() {
        assertThat(Nicknames.key("OwN_셔틀")).isEqualTo(Nicknames.key("own_셔틀"));
    }
}
