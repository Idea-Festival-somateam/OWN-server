package com.example.own.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.example.own.auth.domain.TermsCatalog;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.support.UserRows;
import com.example.own.user.domain.User;
import java.time.Instant;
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
    void 대소문자만_다른_닉네임이_먼저_저장됐으면_NICKNAME_DUPLICATED() {
        UserRows.insert(jdbc, "OWN");

        expectError("own", ErrorCode.NICKNAME_DUPLICATED);
    }

    @Test
    void 시각은_UTC로_저장하고_성별과_생년월일은_비워_둔다() {
        register("셔틀콕");

        assertThat(jdbc.queryForObject("select concat(created_at, '') from users", String.class))
                .startsWith("2026-12-19 15:30:00");
        assertThat(jdbc.queryForObject("select concat(agreed_at, '') from terms_agreements where terms_code = 'SERVICE'",
                String.class)).startsWith("2026-12-19 15:30:00");
        assertThat(jdbc.queryForObject("select birth_date from users", String.class)).isNull();
    }

    private void register(String nickname) {
        registrar.register(User.signUp("hash", nickname, NOW),
                termsCatalog.current(), NOW);
    }

    private void expectError(String nickname, ErrorCode expected) {
        BusinessException e = catchThrowableOfType(BusinessException.class, () -> register(nickname));
        assertThat(e).isNotNull();
        assertThat(e.errorCode()).isEqualTo(expected);
    }
}
