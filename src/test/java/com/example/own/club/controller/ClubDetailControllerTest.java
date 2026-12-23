package com.example.own.club.controller;

import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.club.domain.ClubJoinType;
import com.example.own.club.domain.ClubRole;
import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.support.ClubRows;
import com.example.own.support.UserRows;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** contracts/api/09-club.md의 GET /v1/clubs/{clubId} */
@SpringBootTest
@Transactional
class ClubDetailControllerTest {

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    JwtTokenProvider tokenProvider;

    MockMvc mvc;
    long leaderId;
    long viewerId;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        leaderId = UserRows.insert(jdbc, "셔틀콕");
        viewerId = UserRows.insert(jdbc, "스매시");
    }

    private long club(int capacity, ClubJoinType joinType) {
        return ClubRows.insert(jdbc, "북구 셔틀콕", leaderId, capacity, joinType);
    }

    private ResultActions view(long clubId, long asUser) throws Exception {
        return mvc.perform(get("/v1/clubs/{clubId}", clubId)
                .header("Authorization", "Bearer " + tokenProvider.issueAccess(asUser).value()));
    }

    @Test
    void 로그인하지_않아도_보이고_나에_대한_값은_null이고_멤버_목록은_없다() throws Exception {
        long clubId = club(30, ClubJoinType.APPROVAL);
        ClubRows.addMember(jdbc, clubId, viewerId, ClubRole.MEMBER);

        mvc.perform(get("/v1/clubs/{clubId}", clubId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(15))
                .andExpect(jsonPath("$.clubId").value(clubId))
                .andExpect(jsonPath("$.name").value("북구 셔틀콕"))
                .andExpect(jsonPath("$.memberCount").value(2))
                .andExpect(jsonPath("$.description").value(nullValue()))
                .andExpect(jsonPath("$.leader.userId").value(leaderId))
                .andExpect(jsonPath("$.leader.nickname").value("셔틀콕"))
                .andExpect(jsonPath("$.myRole").value(nullValue()))
                .andExpect(jsonPath("$.myJoinRequest").value(nullValue()))
                .andExpect(jsonPath("$.joinable").value(nullValue()))
                .andExpect(jsonPath("$.createdAt", matchesPattern(".*\\+09:00")))
                .andExpect(jsonPath("$.members").doesNotExist());
    }

    @ParameterizedTest
    @EnumSource(value = ClubRole.class, names = {"STAFF", "MEMBER"})
    void 멤버면_내_역할을_주고_joinable은_null이다(ClubRole role) throws Exception {
        long clubId = club(30, ClubJoinType.INSTANT);
        ClubRows.addMember(jdbc, clubId, viewerId, role);

        view(clubId, viewerId).andExpect(status().isOk())
                .andExpect(jsonPath("$.myRole").value(role.name()))
                .andExpect(jsonPath("$.joinable").value(nullValue()));
    }

    @ParameterizedTest
    @EnumSource(ClubJoinType.class)
    void 멤버가_아니고_자리가_있으면_가입할_수_있다(ClubJoinType joinType) throws Exception {
        view(club(2, joinType), viewerId).andExpect(status().isOk())
                .andExpect(jsonPath("$.myRole").value("NONE"))
                .andExpect(jsonPath("$.joinable.available").value(true))
                .andExpect(jsonPath("$.joinable.reason").value(nullValue()));
    }

    @Test
    void 정원이_차면_바로_가입_클럽은_CLUB_FULL이고_승인_후_가입_클럽은_신청할_수_있다() throws Exception {
        long clubId = club(2, ClubJoinType.INSTANT);
        ClubRows.addMember(jdbc, clubId, viewerId, ClubRole.MEMBER);
        long outsiderId = UserRows.insert(jdbc, "구경꾼");

        view(clubId, outsiderId).andExpect(status().isOk())
                .andExpect(jsonPath("$.joinable.available").value(false))
                .andExpect(jsonPath("$.joinable.reason").value("CLUB_FULL"));

        long approvalId = ClubRows.insert(jdbc, "승인 클럽", leaderId, 2, ClubJoinType.APPROVAL);
        ClubRows.addMember(jdbc, approvalId, viewerId, ClubRole.MEMBER);

        view(approvalId, outsiderId).andExpect(status().isOk())
                .andExpect(jsonPath("$.joinable.available").value(true));
    }

    @Test
    void 없는_클럽이면_404_CLUB_NOT_FOUND() throws Exception {
        mvc.perform(get("/v1/clubs/{clubId}", 999_999))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CLUB_NOT_FOUND"));
    }

    @Test
    void 숫자가_아닌_주소는_로그인_없이_열리지_않는다() throws Exception {
        mvc.perform(get("/v1/clubs/recommended")).andExpect(status().isUnauthorized());
    }
}
