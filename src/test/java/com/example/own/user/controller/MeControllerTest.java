package com.example.own.user.controller;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.global.security.jwt.JwtKeys;
import com.example.own.global.security.jwt.JwtTestSupport;
import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.support.GwangjuRegions;
import com.example.own.support.UserRows;
import com.example.own.user.domain.Level;
import com.example.own.user.domain.PreferredTime;
import com.example.own.user.domain.Sport;
import com.example.own.user.domain.SportPreference;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** contracts/api/02-profile.md의 GET /v1/me (PRD FR-PROF-01, BR-16). */
@SpringBootTest
@Transactional
class MeControllerTest {

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    JwtTokenProvider tokenProvider;

    @Autowired
    JwtKeys keys;

    MockMvc mockMvc;
    long userId;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        userId = UserRows.insert(jdbc, "셔틀콕");
    }

    @Test
    void 선호_조건을_정하지_않은_회원은_빈_배열과_onboardingCompleted_false를_받는다() throws Exception {
        me(userId)
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {
                          "userId": %d,
                          "nickname": "셔틀콕",
                          "profileImageUrl": null,
                          "bio": null,
                          "birthDate": "2000-01-01",
                          "gender": "FEMALE",
                          "visibility": { "genderPublic": true, "agePublic": true, "regionPublic": true },
                          "regions": [],
                          "sports": [],
                          "preferredTimes": [],
                          "attendance": { "recordCount": 0, "attendedCount": null, "lateCount": null, "rate": null },
                          "sportRecords": [],
                          "followerCount": 0,
                          "followingCount": 0,
                          "onboardingCompleted": false
                        }
                        """.formatted(userId), JsonCompareMode.STRICT));
    }

    @Test
    void 선호_조건을_고른_순서대로_돌려주고_onboardingCompleted는_true다() throws Exception {
        jdbc.update("update users set bio = ? where id = ?", "주말마다 칩니다", userId);
        UserRows.insertRegions(jdbc, userId, GwangjuRegions.BUK_GU, GwangjuRegions.GWANGSAN_GU);
        UserRows.insertSports(jdbc, userId,
                new SportPreference(Sport.BADMINTON, null, Level.BEGINNER),
                new SportPreference(Sport.OTHER, "스쿼시", Level.ENTRY));
        UserRows.insertPreferredTimes(jdbc, userId, PreferredTime.WEEKEND_AFTERNOON, PreferredTime.WEEKDAY_EVENING);

        me(userId)
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {
                          "userId": %d,
                          "nickname": "셔틀콕",
                          "profileImageUrl": null,
                          "bio": "주말마다 칩니다",
                          "birthDate": "2000-01-01",
                          "gender": "FEMALE",
                          "visibility": { "genderPublic": true, "agePublic": true, "regionPublic": true },
                          "regions": ["12300", "12330"],
                          "sports": [
                            { "sport": "BADMINTON", "sportOther": null, "level": "BEGINNER" },
                            { "sport": "OTHER", "sportOther": "스쿼시", "level": "ENTRY" }
                          ],
                          "preferredTimes": ["WEEKEND_AFTERNOON", "WEEKDAY_EVENING"],
                          "attendance": { "recordCount": 0, "attendedCount": null, "lateCount": null, "rate": null },
                          "sportRecords": [
                            { "sport": "BADMINTON", "sportOther": null, "ownLevel": "BEGINNER", "ratedGameCount": 0, "performanceAverage": null, "levelComparison": null, "mvpCount": 0, "videoGrade": null },
                            { "sport": "OTHER", "sportOther": "스쿼시", "ownLevel": null, "ratedGameCount": 0, "performanceAverage": null, "levelComparison": null, "mvpCount": 0, "videoGrade": null }
                          ],
                          "followerCount": 0,
                          "followingCount": 0,
                          "onboardingCompleted": true
                        }
                        """.formatted(userId), JsonCompareMode.STRICT));
    }

    @Test
    void 활동_지역만_정했으면_onboardingCompleted는_false다() throws Exception {
        UserRows.insertRegions(jdbc, userId, GwangjuRegions.SEO_GU);
        UserRows.insertPreferredTimes(jdbc, userId, PreferredTime.WEEKDAY_NIGHT);

        me(userId).andExpect(jsonPath("$.onboardingCompleted").value(false));
    }

    @Test
    void 관심_종목만_정했으면_onboardingCompleted는_false다() throws Exception {
        UserRows.insertSports(jdbc, userId, new SportPreference(Sport.TENNIS, null, Level.ADVANCED));

        me(userId).andExpect(jsonPath("$.onboardingCompleted").value(false));
    }

    @Test
    void 공개_설정을_모두_꺼도_본인에게는_이메일_생년월일_성별_활동_지역을_보여준다() throws Exception {
        jdbc.update("update users set gender_public = false, age_public = false, region_public = false where id = ?",
                userId);
        UserRows.insertRegions(jdbc, userId, GwangjuRegions.NAM_GU);

        me(userId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.birthDate").value("2000-01-01"))
                .andExpect(jsonPath("$.gender").value("FEMALE"))
                .andExpect(jsonPath("$.regions[0]").value("12270"))
                .andExpect(jsonPath("$.visibility.genderPublic").value(false))
                .andExpect(jsonPath("$.visibility.agePublic").value(false))
                .andExpect(jsonPath("$.visibility.regionPublic").value(false));
    }

    @Test
    void 내_팔로워_수와_팔로잉_수를_준다_PRD_BR_27() throws Exception {
        long a = UserRows.insert(jdbc, "에이");
        long b = UserRows.insert(jdbc, "비");
        long c = UserRows.insert(jdbc, "씨");
        follow(a, userId);
        follow(b, userId);
        follow(c, userId);
        follow(userId, a);
        follow(b, c); // 다른 사람끼리의 팔로우는 세지 않는다

        me(userId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.followerCount").value(3))
                .andExpect(jsonPath("$.followingCount").value(1));
    }

    @Test
    void 쿼리로_보낸_userId는_무시하고_토큰의_회원_정보를_준다() throws Exception {
        long other = UserRows.insert(jdbc, "다른사람");

        mockMvc.perform(get("/v1/me").param("userId", String.valueOf(other)).header("Authorization", bearer(userId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(userId));
    }

    @Test
    void 토큰이_없으면_401_UNAUTHORIZED() throws Exception {
        expectError(mockMvc.perform(get("/v1/me")), 401, "UNAUTHORIZED");
    }

    @Test
    void 만료된_토큰이면_401_TOKEN_EXPIRED() throws Exception {
        String expired = JwtTestSupport.signRs256(keys.privateKey(), keys.keyId(),
                JwtTestSupport.validAccessClaims(userId, Instant.now().minus(Duration.ofMinutes(31))).build());

        expectError(mockMvc.perform(get("/v1/me").header("Authorization", "Bearer " + expired)), 401, "TOKEN_EXPIRED");
    }

    @Test
    void 토큰의_회원이_DB에_없으면_404_USER_NOT_FOUND() throws Exception {
        expectError(me(userId + 1000), 404, "USER_NOT_FOUND");
    }

    private void follow(long follower, long followee) {
        jdbc.update("insert into follows (follower_id, followee_id, followed_at) values (?, ?, '2026-12-21 00:00:00')",
                follower, followee);
    }

    private ResultActions me(long tokenUserId) throws Exception {
        return mockMvc.perform(get("/v1/me").header("Authorization", bearer(tokenUserId)));
    }

    private String bearer(long tokenUserId) {
        return "Bearer " + tokenProvider.issueAccess(tokenUserId).value();
    }

    private static void expectError(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.details").isArray());
    }
}
