package com.example.own.support;

import com.example.own.user.domain.Nicknames;
import com.example.own.user.domain.PreferredTime;
import com.example.own.user.domain.Region;
import com.example.own.user.domain.SportPreference;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 테스트에 필요한 회원을 DB에 바로 넣는다. 비밀번호 해시는 로그인할 수 없는 값이다.
 * 선호 조건 저장 API(PUT /v1/me/preferences)가 생기기 전에도 쓸 수 있게 선호 조건도 바로 넣는다. 넣은 순서가 보여 주는 순서다.
 */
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

    public static void insertRegions(JdbcTemplate jdbc, long userId, Region... regions) {
        for (int i = 0; i < regions.length; i++) {
            jdbc.update("insert into user_regions (user_id, display_order, region) values (?, ?, ?)",
                    userId, i, regions[i].name());
        }
    }

    public static void insertSports(JdbcTemplate jdbc, long userId, SportPreference... sports) {
        for (int i = 0; i < sports.length; i++) {
            jdbc.update("""
                    insert into user_sports (user_id, display_order, sport, sport_other, sport_level)
                    values (?, ?, ?, ?, ?)
                    """, userId, i, sports[i].getSport().name(), sports[i].getSportOther(),
                    sports[i].getLevel().name());
        }
    }

    public static void insertPreferredTimes(JdbcTemplate jdbc, long userId, PreferredTime... times) {
        for (int i = 0; i < times.length; i++) {
            jdbc.update("insert into user_preferred_times (user_id, display_order, preferred_time) values (?, ?, ?)",
                    userId, i, times[i].name());
        }
    }
}
