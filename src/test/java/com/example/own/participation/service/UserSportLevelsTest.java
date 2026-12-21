package com.example.own.participation.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.own.support.UserRows;
import com.example.own.user.domain.Level;
import com.example.own.user.domain.Sport;
import com.example.own.user.domain.SportPreference;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** 프로필에 저장한 종목별 수준을 참가 조건 검사가 읽는다 (BR-19). 실제 SportLevels 빈을 쓴다. */
@SpringBootTest
@Transactional
class UserSportLevelsTest {

    @Autowired
    SportLevels sportLevels;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void 프로필에_저장한_종목_수준을_돌려준다() {
        long userId = UserRows.insert(jdbc, "levels@example.com", "수준왕");
        UserRows.insertSports(jdbc, userId, new SportPreference(Sport.BADMINTON, null, Level.INTERMEDIATE),
                new SportPreference(Sport.RUNNING, null, Level.ENTRY));

        assertThat(sportLevels.levelOf(userId, Sport.BADMINTON)).contains(Level.INTERMEDIATE);
        assertThat(sportLevels.levelOf(userId, Sport.RUNNING)).contains(Level.ENTRY);
    }

    @Test
    void 정하지_않은_종목이면_비어_있다() {
        long userId = UserRows.insert(jdbc, "nolevel@example.com", "수준없음");
        UserRows.insertSports(jdbc, userId, new SportPreference(Sport.BADMINTON, null, Level.BEGINNER));

        assertThat(sportLevels.levelOf(userId, Sport.TENNIS)).isEmpty();
        assertThat(sportLevels.levelOf(999999L, Sport.BADMINTON)).isEmpty();
    }
}
