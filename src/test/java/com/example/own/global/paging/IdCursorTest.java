package com.example.own.global.paging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class IdCursorTest {

    @Test
    void 계약_예시와_같은_모양으로_만든다() {
        assertThat(IdCursor.encode(120)).isEqualTo("eyJpZCI6MTIwfQ");
        assertThat(IdCursor.decode("eyJpZCI6MTIwfQ")).isEqualTo(120L);
    }

    @Test
    void 커서가_없으면_처음부터다() {
        assertThat(IdCursor.decode(null)).isNull();
    }

    @Test
    void 만든_커서는_다시_읽힌다() {
        assertThat(IdCursor.decode(IdCursor.encode(Long.MAX_VALUE / 10))).isEqualTo(Long.MAX_VALUE / 10);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "abc$", "!!!!", "{\"id\":1}"})
    void Base64가_아니면_400(String cursor) {
        expectInvalid(cursor);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"id\":0}", "{\"id\":-1}", "{\"id\":01}", "{\"id\":\"1\"}", "{\"id\":1,\"x\":2}",
            "{\"id\":9999999999999999999}", "{\"id\": 1}", "[1]", "null"})
    void 서버가_만든_모양이_아니면_400(String json) {
        expectInvalid(Base64.getUrlEncoder().withoutPadding().encodeToString(json.getBytes(StandardCharsets.UTF_8)));
    }

    private static void expectInvalid(String cursor) {
        assertThatThrownBy(() -> IdCursor.decode(cursor))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.INVALID_REQUEST));
    }
}
