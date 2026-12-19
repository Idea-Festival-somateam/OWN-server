package com.example.own.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.example.own.auth.domain.TermsCatalog;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.support.UserRows;
import com.example.own.user.domain.Gender;
import com.example.own.user.domain.User;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** 중복 확인을 통과한 뒤 다른 사람이 먼저 가입한 경우를 DB 유니크 제약으로 확인한다 (동시 가입). */
@SpringBootTest
@Transactional
class UserRegistrarTest {

    static final Instant NOW = Instant.parse("2026-12-19T15:30:00Z"); // 한국은 20일 0시 30분

    @Autowired
    UserRegistrar registrar;

    @Autowired
    TermsCatalog termsCatalog;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void 이메일이_먼저_저장됐으면_EMAIL_ALREADY_REGISTERED() {
        UserRows.insert(jdbc, "user@example.com", "다른사람");

        expectError("user@example.com", "셔틀콕", ErrorCode.EMAIL_ALREADY_REGISTERED);
    }

    @Test
    void 대소문자만_다른_닉네임이_먼저_저장됐으면_NICKNAME_DUPLICATED() {
        UserRows.insert(jdbc, "other@example.com", "OWN");

        expectError("user@example.com", "own", ErrorCode.NICKNAME_DUPLICATED);
    }

    @Test
    void 시각은_UTC로_저장하고_생년월일은_그대로_저장한다() {
        register("user@example.com", "셔틀콕");

        assertThat(jdbc.queryForObject("select cast(created_at as varchar) from users", String.class))
                .startsWith("2026-12-19 15:30:00");
        assertThat(jdbc.queryForObject("select cast(agreed_at as varchar) from terms_agreements where terms_code = 'SERVICE'",
                String.class)).startsWith("2026-12-19 15:30:00");
        assertThat(jdbc.queryForObject("select cast(birth_date as varchar) from users", String.class))
                .isEqualTo("2008-03-15");
    }

    private void register(String email, String nickname) {
        registrar.register(User.signUp(email, "hash", nickname, LocalDate.of(2008, 3, 15), Gender.FEMALE, NOW),
                termsCatalog.current(), NOW);
    }

    private void expectError(String email, String nickname, ErrorCode expected) {
        BusinessException e = catchThrowableOfType(BusinessException.class, () -> register(email, nickname));
        assertThat(e).isNotNull();
        assertThat(e.errorCode()).isEqualTo(expected);
    }
}
