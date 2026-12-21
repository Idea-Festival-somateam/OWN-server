package com.example.own.support;

import com.example.own.user.domain.Nicknames;
import org.springframework.jdbc.core.JdbcTemplate;

/** 테스트에 필요한 회원을 DB에 바로 넣는다. 비밀번호 해시는 로그인할 수 없는 값이다. */
public final class UserRows {

    private UserRows() {
    }

    public static long insert(JdbcTemplate jdbc, String email, String nickname) {
        jdbc.update("""
                insert into users (email, password_hash, nickname, nickname_key, birth_date, gender,
                                   gender_public, age_public, region_public, created_at)
                values (?, 'x', ?, ?, '2000-01-01', 'FEMALE', true, true, true, '2026-12-01 00:00:00')
                """, email, nickname, Nicknames.key(nickname));
        return jdbc.queryForObject("select id from users where email = ?", Long.class, email);
    }
}
