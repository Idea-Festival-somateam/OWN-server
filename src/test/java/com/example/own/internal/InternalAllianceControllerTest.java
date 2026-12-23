package com.example.own.internal;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.club.domain.ClubJoinType;
import com.example.own.club.domain.ClubRole;
import com.example.own.internal.security.InternalTokenFilter;
import com.example.own.support.ClubRows;
import com.example.own.support.UserRows;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** GET /internal/v1/alliances/{allianceId}/chat-membership, summary (contracts/api/07-server-to-server.md). */
@SpringBootTest
@Transactional
class InternalAllianceControllerTest {

    static final String TOKEN = "test-internal-token";

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcTemplate jdbc;

    MockMvc mvc;
    long leaderA;
    long leaderB;
    long staff;
    long member;
    long clubA;
    long clubB;
    long allianceId;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        leaderA = UserRows.insert(jdbc, "셔틀콕");
        leaderB = UserRows.insert(jdbc, "스매시");
        staff = UserRows.insert(jdbc, "운영진");
        member = UserRows.insert(jdbc, "멤버");
        clubA = ClubRows.insert(jdbc, "에이클럽", leaderA, 30, ClubJoinType.INSTANT);
        clubB = ClubRows.insert(jdbc, "비클럽", leaderB, 30, ClubJoinType.INSTANT);
        ClubRows.addMember(jdbc, clubB, staff, ClubRole.STAFF);
        ClubRows.addMember(jdbc, clubA, member, ClubRole.MEMBER);
        jdbc.update("insert into club_alliances (club_a_id, club_b_id, allied_at) values (?, ?, '2026-12-20 00:00:00')",
                clubA, clubB);
        allianceId = jdbc.queryForObject("select id from club_alliances where club_a_id = ?", Long.class, clubA);
    }

    @Test
    void 두_클럽의_클럽장과_운영진만_멤버다() throws Exception {
        for (long userId : new long[] {leaderA, leaderB, staff}) {
            membership(allianceId, userId).andExpect(status().isOk())
                    .andExpect(jsonPath("$.allianceId").value(allianceId))
                    .andExpect(jsonPath("$.member").value(true));
        }
        membership(allianceId, member).andExpect(jsonPath("$.member").value(false));
        membership(allianceId, Long.MAX_VALUE).andExpect(jsonPath("$.member").value(false));
    }

    @Test
    void 요약은_두_클럽의_이름과_사진을_준다() throws Exception {
        summary(allianceId).andExpect(status().isOk())
                .andExpect(jsonPath("$.allianceId").value(allianceId))
                .andExpect(jsonPath("$.clubs[*].clubId", contains((int) clubA, (int) clubB)))
                .andExpect(jsonPath("$.clubs[*].name", contains("에이클럽", "비클럽")))
                .andExpect(jsonPath("$.clubs[0].imageUrl").value(nullValue()));
    }

    @Test
    void 풀린_연합은_404이고_내부_토큰이_없으면_401이다() throws Exception {
        mvc.perform(get("/internal/v1/alliances/{id}/summary", allianceId)).andExpect(status().isUnauthorized());
        jdbc.update("delete from club_alliances where id = ?", allianceId);

        membership(allianceId, leaderA).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ALLIANCE_NOT_FOUND"));
        summary(allianceId).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ALLIANCE_NOT_FOUND"));
    }

    private ResultActions membership(long id, long userId) throws Exception {
        return mvc.perform(get("/internal/v1/alliances/{id}/chat-membership", id).param("userId", "" + userId)
                .header(InternalTokenFilter.HEADER, TOKEN));
    }

    private ResultActions summary(long id) throws Exception {
        return mvc.perform(get("/internal/v1/alliances/{id}/summary", id).header(InternalTokenFilter.HEADER, TOKEN));
    }
}
