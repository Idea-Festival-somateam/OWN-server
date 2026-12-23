package com.example.own.internal;

import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.club.domain.ClubJoinType;
import com.example.own.club.domain.ClubRole;
import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.internal.security.InternalTokenFilter;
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

/** GET /internal/v1/clubs/{clubId}/chat-membership, summary (contracts/api/07-server-to-server.md, PRD v2 BR-49). */
@SpringBootTest
@Transactional
class InternalClubControllerTest {

    static final String TOKEN = "test-internal-token";

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    JwtTokenProvider tokenProvider;

    MockMvc mvc;
    long leaderId;
    long userId;
    long clubId;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        leaderId = UserRows.insert(jdbc, "셔틀콕");
        userId = UserRows.insert(jdbc, "스매시");
        clubId = ClubRows.insert(jdbc, "Own Club", leaderId, 30, ClubJoinType.APPROVAL);
    }

    private ResultActions membership(long club, long user) throws Exception {
        return mvc.perform(get("/internal/v1/clubs/{clubId}/chat-membership", club).param("userId", "" + user)
                .header(InternalTokenFilter.HEADER, TOKEN));
    }

    private ResultActions summary(long club) throws Exception {
        return mvc.perform(get("/internal/v1/clubs/{clubId}/summary", club).header(InternalTokenFilter.HEADER, TOKEN));
    }

    @Test
    void 클럽장은_LEADER_멤버다() throws Exception {
        membership(clubId, leaderId).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$.clubId").value(clubId))
                .andExpect(jsonPath("$.member").value(true))
                .andExpect(jsonPath("$.role").value("LEADER"));
    }

    @ParameterizedTest
    @EnumSource(value = ClubRole.class, names = {"STAFF", "MEMBER"})
    void 운영진과_멤버는_그_역할의_멤버다(ClubRole role) throws Exception {
        ClubRows.addMember(jdbc, clubId, userId, role);

        membership(clubId, userId).andExpect(jsonPath("$.member").value(true))
                .andExpect(jsonPath("$.role").value(role.name()));
    }

    @Test
    void 멤버가_아니거나_신청만_했거나_없는_회원이면_NONE이다() throws Exception {
        jdbc.update("""
                insert into club_join_requests (club_id, user_id, pending_user_id, status, created_at, expires_at)
                values (?, ?, ?, 'PENDING', now(), '2099-01-01 00:00:00')
                """, clubId, userId, userId);

        membership(clubId, userId).andExpect(status().isOk()).andExpect(jsonPath("$.member").value(false))
                .andExpect(jsonPath("$.role").value("NONE"));
        membership(clubId, Long.MAX_VALUE).andExpect(status().isOk()).andExpect(jsonPath("$.role").value("NONE"));
    }

    @Test
    void 없는_클럽이면_404_CLUB_NOT_FOUND() throws Exception {
        membership(Long.MAX_VALUE, leaderId).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CLUB_NOT_FOUND"));
    }

    @Test
    void 요약은_클럽_이름과_사진을_준다() throws Exception {
        String imageUrl = "https://own-test.s3.ap-northeast-2.amazonaws.com/club/7_1734400000_a.jpg";
        jdbc.update("update clubs set image_url = ? where id = ?", imageUrl, clubId);

        summary(clubId).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$.clubId").value(clubId))
                .andExpect(jsonPath("$.name").value("Own Club"))
                .andExpect(jsonPath("$.imageUrl").value(imageUrl));
    }

    @Test
    void 사진이_없는_클럽의_요약은_imageUrl이_null이다() throws Exception {
        summary(clubId).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$.imageUrl").value(nullValue()));
    }

    @Test
    void 없는_클럽의_요약은_404_CLUB_NOT_FOUND() throws Exception {
        summary(Long.MAX_VALUE).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("CLUB_NOT_FOUND"));
    }

    @Test
    void 요약도_내부_토큰이_없거나_사용자_토큰이면_401() throws Exception {
        mvc.perform(get("/internal/v1/clubs/{clubId}/summary", clubId)).andExpect(status().isUnauthorized());
        mvc.perform(get("/internal/v1/clubs/{clubId}/summary", clubId)
                        .header("Authorization", "Bearer " + tokenProvider.issueAccess(leaderId).value()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void 내부_토큰이_없거나_사용자_토큰이면_401() throws Exception {
        mvc.perform(get("/internal/v1/clubs/{clubId}/chat-membership", clubId).param("userId", "" + leaderId))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/internal/v1/clubs/{clubId}/chat-membership", clubId).param("userId", "" + leaderId)
                        .header("Authorization", "Bearer " + tokenProvider.issueAccess(leaderId).value()))
                .andExpect(status().isUnauthorized());
    }
}
