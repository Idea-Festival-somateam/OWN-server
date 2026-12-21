package com.example.own.participation.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.own.support.UserRows;
import com.example.own.user.domain.Level;
import com.example.own.user.domain.Sport;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** 프로필의 관심 종목에서 종목별 수준을 읽는다 (PRD BR-02, BR-19). */
@SpringBootTest
@Transactional
class UserSportLevelsTest {

    @Autowired
    SportLevels sportLevels;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    EntityManager em;

    long userId;
    int order;

    @BeforeEach
    void setUp() {
        userId = UserRows.insert(jdbc, "user@example.com", "스매시");
    }

    private void prefer(Sport sport, String sportOther, Level level) {
        jdbc.update("insert into user_sports (display_order, user_id, sport, sport_other, sport_level) values (?, ?, ?, ?, ?)",
                order++, userId, sport.name(), sportOther, level.name());
        em.clear();
    }

    @Test
    void 관심_종목에_정한_수준을_돌려준다() {
        prefer(Sport.BADMINTON, null, Level.BEGINNER);
        prefer(Sport.SOCCER, null, Level.ADVANCED);

        assertThat(sportLevels.levelOf(userId, Sport.BADMINTON, null)).contains(Level.BEGINNER);
        assertThat(sportLevels.levelOf(userId, Sport.SOCCER, null)).contains(Level.ADVANCED);
    }

    @Test
    void 관심_종목에_없는_종목은_수준을_정하지_않은_것이다() {
        prefer(Sport.BADMINTON, null, Level.BEGINNER);

        assertThat(sportLevels.levelOf(userId, Sport.TENNIS, null)).isEmpty();
    }

    @Test
    void 관심_종목이_하나도_없으면_비어_있다() {
        assertThat(sportLevels.levelOf(userId, Sport.BADMINTON, null)).isEmpty();
    }

    @Test
    void 기타_종목은_이름이_같을_때만_수준을_돌려주고_공백과_대소문자는_무시한다() {
        prefer(Sport.OTHER, "Fencing", Level.INTERMEDIATE);
        prefer(Sport.OTHER, "펜싱", Level.ENTRY);

        assertThat(sportLevels.levelOf(userId, Sport.OTHER, "fencing")).contains(Level.INTERMEDIATE);
        assertThat(sportLevels.levelOf(userId, Sport.OTHER, "  FENCING ")).contains(Level.INTERMEDIATE);
        assertThat(sportLevels.levelOf(userId, Sport.OTHER, "펜싱")).contains(Level.ENTRY);
        assertThat(sportLevels.levelOf(userId, Sport.OTHER, "양궁")).isEmpty();
        assertThat(sportLevels.levelOf(userId, Sport.OTHER, null)).isEmpty();
    }

    @Test
    void 기타가_아닌_종목은_이름을_무시한다() {
        prefer(Sport.BADMINTON, null, Level.ADVANCED);

        assertThat(sportLevels.levelOf(userId, Sport.BADMINTON, "아무 이름")).contains(Level.ADVANCED);
    }

    @Test
    void 기타_수준은_다른_종목에_적용되지_않는다() {
        prefer(Sport.OTHER, "펜싱", Level.ENTRY);

        assertThat(sportLevels.levelOf(userId, Sport.BADMINTON, null)).isEmpty();
    }

    @Test
    void 없는_회원이면_비어_있다() {
        assertThat(sportLevels.levelOf(userId + 9999, Sport.BADMINTON, null)).isEmpty();
    }
}
