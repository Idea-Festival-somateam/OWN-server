package com.example.own.user.controller;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.support.UserRows;
import com.example.own.user.domain.Level;
import com.example.own.user.domain.PreferredTime;
import com.example.own.user.domain.Region;
import com.example.own.user.domain.Sport;
import com.example.own.user.domain.SportPreference;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * GET /v1/me를 테스트 트랜잭션 없이 부른다. 운영처럼 open-in-view가 꺼진 상태에서
 * 지연 로딩 목록(지역, 종목, 선호 시간)을 서비스 트랜잭션 안에서 다 읽는지 확인한다.
 * MeControllerTest는 클래스 전체가 @Transactional이라 트랜잭션 밖에서 목록을 읽어도 통과해서 이것을 잡지 못한다.
 * 그래서 이 클래스에는 @Transactional을 붙이지 않고, 넣은 행은 @AfterEach에서 지운다.
 */
@SpringBootTest
class MeOutsideTransactionTest {

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    JwtTokenProvider tokenProvider;

    MockMvc mockMvc;
    long userId;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        userId = UserRows.insert(jdbc, "outside-tx@example.com", "트랜잭션밖");
        UserRows.insertRegions(jdbc, userId, Region.BUK_GU, Region.GWANGSAN_GU);
        UserRows.insertSports(jdbc, userId, new SportPreference(Sport.BADMINTON, null, Level.BEGINNER));
        UserRows.insertPreferredTimes(jdbc, userId, PreferredTime.WEEKDAY_EVENING);
    }

    @AfterEach
    void tearDown() {
        for (String table : List.of("user_regions", "user_sports", "user_preferred_times")) {
            jdbc.update("delete from " + table + " where user_id = ?", userId);
        }
        jdbc.update("delete from users where id = ?", userId);
    }

    @Test
    void 테스트_트랜잭션이_없어도_목록을_모두_담아_200을_준다() throws Exception {
        mockMvc.perform(get("/v1/me").header("Authorization", "Bearer " + tokenProvider.issueAccess(userId).value()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.regions[1]").value("GWANGSAN_GU"))
                .andExpect(jsonPath("$.sports[0].sport").value("BADMINTON"))
                .andExpect(jsonPath("$.preferredTimes[0]").value("WEEKDAY_EVENING"))
                .andExpect(jsonPath("$.onboardingCompleted").value(true));
    }
}
