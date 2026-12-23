package com.example.own.user.controller;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.global.config.ClockConfig;
import com.example.own.global.security.jwt.JwtKeys;
import com.example.own.global.security.jwt.JwtTestSupport;
import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.support.GwangjuRegions;
import com.example.own.support.UserRows;
import com.example.own.user.domain.Level;
import com.example.own.user.domain.Sport;
import com.example.own.user.domain.SportPreference;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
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

/** contracts/api/02-profile.md의 GET /v1/users/{userId} (PRD FR-PROF-01, BR-16). */
@SpringBootTest
@Transactional
class UserProfileControllerTest {

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    JwtTokenProvider tokenProvider;

    @Autowired
    JwtKeys keys;

    MockMvc mockMvc;
    long targetId;
    long viewerId;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        targetId = UserRows.insert(jdbc, "셔틀콕");
        viewerId = UserRows.insert(jdbc, "구경꾼");
        jdbc.update("update users set bio = '주말마다 칩니다', birth_date = ? where id = ?",
                today().minusYears(17), targetId);
        UserRows.insertRegions(jdbc, targetId, GwangjuRegions.BUK_GU, GwangjuRegions.NAM_GU);
        UserRows.insertSports(jdbc, targetId, new SportPreference(Sport.BADMINTON, null, Level.BEGINNER),
                new SportPreference(Sport.OTHER, "요가", Level.ENTRY));
    }

    @Test
    void 모두_공개면_계약의_UserPublic을_그대로_준다_이메일과_생년월일은_없다() throws Exception {
        profile(targetId, null)
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {
                          "userId": %d,
                          "nickname": "셔틀콕",
                          "profileImageUrl": null,
                          "bio": "주말마다 칩니다",
                          "regions": ["12300", "12270"],
                          "sports": [
                            { "sport": "BADMINTON", "sportOther": null, "level": "BEGINNER" },
                            { "sport": "OTHER", "sportOther": "요가", "level": "ENTRY" }
                          ],
                          "gender": "FEMALE",
                          "ageGroup": 10,
                          "attendance": { "recordCount": 0, "attendedCount": null, "lateCount": null, "rate": null },
                          "sportRecords": [
                            { "sport": "BADMINTON", "sportOther": null, "ownLevel": "BEGINNER", "ratedGameCount": 0, "performanceAverage": null, "levelComparison": null, "mvpCount": 0, "videoGrade": null },
                            { "sport": "OTHER", "sportOther": "요가", "ownLevel": null, "ratedGameCount": 0, "performanceAverage": null, "levelComparison": null, "mvpCount": 0, "videoGrade": null }
                          ],
                          "followerCount": 0,
                          "followingCount": 0,
                          "isFollowing": false
                        }
                        """.formatted(targetId), JsonCompareMode.STRICT));
    }

    @Test
    void 비공개로_한_성별_나이대_활동_지역은_null이다() throws Exception {
        jdbc.update("update users set gender_public = false, age_public = false, region_public = false where id = ?",
                targetId);

        profile(targetId, viewerId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gender").isEmpty())
                .andExpect(jsonPath("$.ageGroup").isEmpty())
                .andExpect(jsonPath("$.regions").isEmpty())
                // 항상 공개인 것은 그대로 (BR-16)
                .andExpect(jsonPath("$.nickname").value("셔틀콕"))
                .andExpect(jsonPath("$.bio").value("주말마다 칩니다"))
                .andExpect(jsonPath("$.sports.length()").value(2));
    }

    @Test
    void 하나만_비공개면_그것만_null이다() throws Exception {
        jdbc.update("update users set age_public = false where id = ?", targetId);

        profile(targetId, viewerId)
                .andExpect(jsonPath("$.gender").value("FEMALE"))
                .andExpect(jsonPath("$.ageGroup").isEmpty())
                .andExpect(jsonPath("$.regions[0]").value("12300"));
    }

    @Test
    void 오늘이_20번째_생일이면_나이대는_20이다() throws Exception {
        jdbc.update("update users set birth_date = ? where id = ?", today().minusYears(20), targetId);
        profile(targetId, null).andExpect(jsonPath("$.ageGroup").value(20));
    }

    @Test
    void 내일이_20번째_생일이면_아직_19세라_나이대는_10이다() throws Exception {
        jdbc.update("update users set birth_date = ? where id = ?", today().minusYears(20).plusDays(1), targetId);
        profile(targetId, null).andExpect(jsonPath("$.ageGroup").value(10));
    }

    @Test
    void 지역이_공개지만_정하지_않았으면_빈_배열이다() throws Exception {
        jdbc.update("delete from user_regions where user_id = ?", targetId);

        profile(targetId, null).andExpect(jsonPath("$.regions").isArray()).andExpect(jsonPath("$.regions").isEmpty());
    }

    @Test
    void 팔로워_수와_팔로잉_수를_준다_PRD_BR_27() throws Exception {
        long a = UserRows.insert(jdbc, "에이");
        long b = UserRows.insert(jdbc, "비");
        follow(a, targetId);
        follow(b, targetId);
        follow(targetId, a);
        follow(a, b); // 다른 사람끼리의 팔로우는 세지 않는다

        profile(targetId, null)
                .andExpect(jsonPath("$.followerCount").value(2))
                .andExpect(jsonPath("$.followingCount").value(1));
    }

    @Test
    void 보는_사람과_차단_관계인_사람의_팔로우도_수에_들어간다() throws Exception {
        // 목록에서는 빠지지만 수는 줄이지 않는다 (2026-12-21 결정)
        long blocked = UserRows.insert(jdbc, "차단함");
        follow(blocked, targetId);
        follow(targetId, blocked);
        jdbc.update("insert into blocks (blocker_id, blocked_id, blocked_at) values (?, ?, '2026-12-21 00:00:00')",
                viewerId, blocked);

        profile(targetId, viewerId)
                .andExpect(jsonPath("$.followerCount").value(1))
                .andExpect(jsonPath("$.followingCount").value(1));
    }

    @Test
    void 내가_팔로우_중이면_isFollowing은_true다() throws Exception {
        follow(viewerId, targetId);

        profile(targetId, viewerId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isFollowing").value(true))
                .andExpect(jsonPath("$.followerCount").value(1));
    }

    @Test
    void 상대만_나를_팔로우하면_isFollowing은_false다() throws Exception {
        follow(targetId, viewerId);

        profile(targetId, viewerId)
                .andExpect(jsonPath("$.isFollowing").value(false))
                .andExpect(jsonPath("$.followingCount").value(1));
    }

    @Test
    void 로그인하지_않았으면_isFollowing은_false이고_수는_그대로다() throws Exception {
        follow(viewerId, targetId);

        profile(targetId, null)
                .andExpect(jsonPath("$.isFollowing").value(false))
                .andExpect(jsonPath("$.followerCount").value(1));
    }

    @Test
    void 내_프로필이면_isFollowing은_false다() throws Exception {
        follow(viewerId, targetId);

        profile(targetId, targetId).andExpect(jsonPath("$.isFollowing").value(false));
    }

    @Test
    void 내_프로필을_봐도_공개_설정을_똑같이_적용한다() throws Exception {
        jdbc.update("update users set gender_public = false where id = ?", targetId);

        profile(targetId, targetId).andExpect(jsonPath("$.gender").isEmpty());
    }

    @Test
    void 없는_사용자면_404_USER_NOT_FOUND() throws Exception {
        profile(999_999L, null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
    }

    @Test
    void userId가_숫자가_아니면_400_INVALID_REQUEST() throws Exception {
        mockMvc.perform(get("/v1/users/abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    void 공개_API여도_만료된_토큰을_보내면_401_TOKEN_EXPIRED() throws Exception {
        // contracts/jwt.md: 공개 API에 토큰을 보냈는데 틀리거나 만료됐으면 비회원으로 처리하지 않고 401
        String expired = JwtTestSupport.signRs256(keys.privateKey(), keys.keyId(),
                JwtTestSupport.validAccessClaims(viewerId, Instant.now().minus(Duration.ofMinutes(31))).build());
        mockMvc.perform(get("/v1/users/" + targetId).header("Authorization", "Bearer " + expired))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("TOKEN_EXPIRED"));
    }

    private void follow(long follower, long followee) {
        jdbc.update("insert into follows (follower_id, followee_id, followed_at) values (?, ?, '2026-12-21 00:00:00')",
                follower, followee);
    }

    private ResultActions profile(long userId, Long viewer) throws Exception {
        var request = get("/v1/users/" + userId);
        if (viewer != null) {
            request.header("Authorization", "Bearer " + tokenProvider.issueAccess(viewer).value());
        }
        return mockMvc.perform(request);
    }

    private static LocalDate today() {
        return LocalDate.now(ClockConfig.SEOUL);
    }
}
