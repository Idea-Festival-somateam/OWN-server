package com.example.own.club.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.club.domain.ClubJoinType;
import com.example.own.club.domain.ClubRole;
import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.support.ClubRows;
import com.example.own.support.UserRows;
import com.example.own.user.domain.Level;
import com.example.own.user.domain.Region;
import com.example.own.user.domain.Sport;
import com.example.own.user.domain.SportPreference;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** contracts/api/09-club.md의 멤버 목록, 강퇴, 운영진, 클럽장 넘기기, 해체. PRD v2 10장 권한표의 1단계 항목. */
@SpringBootTest
@Transactional
class ClubManageControllerTest {

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    EntityManager entityManager;

    @Autowired
    JwtTokenProvider tokenProvider;

    MockMvc mockMvc;
    long leader;
    long staff;
    long staff2;
    long member;
    long outsider;
    long club;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        leader = UserRows.insert(jdbc, "클럽장");
        staff = UserRows.insert(jdbc, "운영진");
        staff2 = UserRows.insert(jdbc, "운영진둘");
        member = UserRows.insert(jdbc, "멤버");
        outsider = UserRows.insert(jdbc, "외부인");
        club = ClubRows.insert(jdbc, "관리클럽", leader, 10, ClubJoinType.INSTANT);
        ClubRows.addMember(jdbc, club, member, ClubRole.MEMBER);
        ClubRows.addMember(jdbc, club, staff, ClubRole.STAFF);
        ClubRows.addMember(jdbc, club, staff2, ClubRole.STAFF);
    }

    @Test
    void 멤버_목록은_멤버만_보고_클럽장_운영진_멤버_순이다() throws Exception {
        as(member, get("/v1/clubs/{id}/members", club))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].userId",
                        contains((int) leader, (int) staff, (int) staff2, (int) member)))
                .andExpect(jsonPath("$.content[0].role").value("LEADER"))
                .andExpect(jsonPath("$.content[0].nickname").value("클럽장"))
                .andExpect(jsonPath("$.content[0].joinedAt").exists())
                .andExpect(jsonPath("$.totalElements").value(4));

        expect(as(outsider, get("/v1/clubs/{id}/members", club)), 403, "NOT_CLUB_MEMBER");
        mockMvc.perform(get("/v1/clubs/{id}/members", club)).andExpect(status().isUnauthorized());
    }

    @Test
    void 강퇴는_운영진이_멤버를_클럽장이_운영진까지_한다() throws Exception {
        expect(kick(member, staff), 403, "NOT_CLUB_STAFF");
        expect(kick(outsider, member), 403, "NOT_CLUB_STAFF");
        expect(kick(staff, staff2), 403, "NOT_CLUB_LEADER");
        expect(kick(staff, leader), 400, "CANNOT_TARGET_LEADER");
        expect(kick(leader, leader), 400, "CANNOT_TARGET_LEADER");
        expect(kick(leader, outsider), 404, "CLUB_MEMBER_NOT_FOUND");

        kick(staff, member).andExpect(status().isNoContent());
        kick(leader, staff2).andExpect(status().isNoContent());

        entityManager.flush();
        assertThat(count("select member_count from clubs where id = " + club)).isEqualTo(2);
        assertThat(count("select count(*) from club_kicked_members where club_id = " + club)).isEqualTo(2);
        assertThat(count("select count(*) from outbox_event where type = 'club.left'")).isEqualTo(2);
        assertThat(jdbc.queryForList("select message from outbox_event where type = 'club.left'", String.class))
                .allMatch(message -> message.contains("KICKED"));
    }

    @Test
    void 강퇴된_사람은_풀어_줄_때까지_가입할_수_없고_추천에도_안_나온다() throws Exception {
        UserRows.insertRegions(jdbc, member, Region.of("12300"));
        UserRows.insertSports(jdbc, member, new SportPreference(Sport.BADMINTON, null, Level.BEGINNER));
        kick(leader, member).andExpect(status().isNoContent());

        expect(as(member, post("/v1/clubs/{id}/members", club)), 403, "CLUB_KICKED");
        as(member, get("/v1/clubs/{id}", club))
                .andExpect(jsonPath("$.joinable.available").value(false))
                .andExpect(jsonPath("$.joinable.reason").value("CLUB_KICKED"));
        as(member, get("/v1/clubs/recommended")).andExpect(jsonPath("$.content", empty()));
        as(staff, get("/v1/clubs/{id}/kicked-members", club))
                .andExpect(jsonPath("$.content[*].userId", contains((int) member)))
                .andExpect(jsonPath("$.content[0].nickname").value("멤버"))
                .andExpect(jsonPath("$.content[0].kickedAt").exists());

        as(staff, delete("/v1/clubs/{id}/kicked-members/{userId}", club, member)).andExpect(status().isNoContent());
        as(staff, delete("/v1/clubs/{id}/kicked-members/{userId}", club, outsider)).andExpect(status().isNoContent());

        as(member, get("/v1/clubs/recommended")).andExpect(jsonPath("$.content[*].clubId", contains((int) club)));
        as(member, post("/v1/clubs/{id}/members", club)).andExpect(status().isCreated());
    }

    @Test
    void 강퇴_목록과_풀기는_클럽장과_운영진만_한다() throws Exception {
        expect(as(member, get("/v1/clubs/{id}/kicked-members", club)), 403, "NOT_CLUB_STAFF");
        expect(as(member, delete("/v1/clubs/{id}/kicked-members/{userId}", club, outsider)), 403, "NOT_CLUB_STAFF");
    }

    @Test
    void 운영진_지정과_해제는_클럽장만_하고_다시_해도_같다() throws Exception {
        expect(as(staff, put("/v1/clubs/{id}/staff/{userId}", club, member)), 403, "NOT_CLUB_LEADER");
        expect(as(staff, delete("/v1/clubs/{id}/staff/{userId}", club, staff2)), 403, "NOT_CLUB_LEADER");
        expect(as(leader, put("/v1/clubs/{id}/staff/{userId}", club, leader)), 400, "CANNOT_TARGET_LEADER");
        expect(as(leader, delete("/v1/clubs/{id}/staff/{userId}", club, outsider)), 404, "CLUB_MEMBER_NOT_FOUND");

        for (int i = 0; i < 2; i++) {
            as(leader, put("/v1/clubs/{id}/staff/{userId}", club, member))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.userId").value(member))
                    .andExpect(jsonPath("$.role").value("STAFF"));
        }
        for (int i = 0; i < 2; i++) {
            as(leader, delete("/v1/clubs/{id}/staff/{userId}", club, member))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.role").value("MEMBER"));
        }
    }

    @Test
    void 클럽장을_넘기면_원래_클럽장은_멤버가_되고_나갈_수_있다() throws Exception {
        expect(handOver(staff, member), 403, "NOT_CLUB_LEADER");
        expect(handOver(leader, leader), 400, "CANNOT_TARGET_LEADER");
        expect(handOver(leader, outsider), 404, "CLUB_MEMBER_NOT_FOUND");
        expect(as(leader, put("/v1/clubs/{id}/leader", club).contentType(MediaType.APPLICATION_JSON).content("{}")),
                400, "INVALID_REQUEST");

        handOver(leader, member)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.myRole").value("MEMBER"))
                .andExpect(jsonPath("$.leader.userId").value(member));

        entityManager.flush();
        assertThat(count("select count(*) from club_members where role = 'LEADER' and club_id = " + club))
                .isEqualTo(1);
        as(leader, delete("/v1/clubs/{id}/members/me", club)).andExpect(status().isNoContent());
    }

    @Test
    void 해체는_클럽장만_하고_없어진_클럽의_이름은_다시_쓸_수_있다() throws Exception {
        jdbc.update("""
                insert into club_join_requests (club_id, user_id, status, pending_user_id, created_at, expires_at)
                values (?, ?, 'PENDING', ?, '2026-12-01 00:00:00', '2099-01-01 00:00:00')
                """, club, outsider, outsider);
        expect(as(member, delete("/v1/clubs/{id}", club)), 403, "NOT_CLUB_LEADER");
        expect(as(outsider, delete("/v1/clubs/{id}", club)), 403, "NOT_CLUB_LEADER");
        kick(leader, member).andExpect(status().isNoContent());
        expect(as(staff, delete("/v1/clubs/{id}", club)), 403, "NOT_CLUB_LEADER");

        as(leader, delete("/v1/clubs/{id}", club)).andExpect(status().isNoContent());

        entityManager.flush();
        for (String table : new String[] {"club_members", "club_join_requests", "club_kicked_members"}) {
            assertThat(count("select count(*) from " + table + " where club_id = " + club)).as(table).isZero();
        }
        assertThat(count("select count(*) from outbox_event where type = 'club.disbanded'")).isEqualTo(1);
        expect(as(leader, get("/v1/clubs/{id}", club)), 404, "CLUB_NOT_FOUND");
        expect(as(leader, delete("/v1/clubs/{id}", club)), 404, "CLUB_NOT_FOUND");
        as(leader, post("/v1/clubs").contentType(MediaType.APPLICATION_JSON).content("""
                {"name":"관리클럽","sport":"SOCCER","region":"12300","capacity":10,"joinType":"INSTANT"}
                """)).andExpect(status().isCreated());
    }

    @Test
    void 승인_후_가입_클럽도_강퇴된_사람은_신청할_수_없고_풀면_신청부터_한다() throws Exception {
        jdbc.update("update clubs set join_type = 'APPROVAL' where id = ?", club);
        kick(leader, member).andExpect(status().isNoContent());

        expect(as(member, post("/v1/clubs/{id}/members", club)), 403, "CLUB_KICKED");
        as(leader, delete("/v1/clubs/{id}/kicked-members/{userId}", club, member)).andExpect(status().isNoContent());
        as(member, post("/v1/clubs/{id}/members", club))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.result").value("REQUESTED"))
                .andExpect(jsonPath("$.myRole").value("NONE"));
    }

    @Test
    void 역할이_바뀌면_바로_권한도_바뀐다() throws Exception {
        as(leader, delete("/v1/clubs/{id}/staff/{userId}", club, staff)).andExpect(status().isOk());
        expect(kick(staff, member), 403, "NOT_CLUB_STAFF");
        expect(as(staff, get("/v1/clubs/{id}/kicked-members", club)), 403, "NOT_CLUB_STAFF");

        handOver(leader, member).andExpect(status().isOk());
        expect(as(leader, delete("/v1/clubs/{id}", club)), 403, "NOT_CLUB_LEADER");
        expect(as(leader, put("/v1/clubs/{id}/staff/{userId}", club, staff)), 403, "NOT_CLUB_LEADER");
        expect(handOver(leader, staff), 403, "NOT_CLUB_LEADER");
        expect(as(member, delete("/v1/clubs/{id}/staff/{userId}", club, member)), 400, "CANNOT_TARGET_LEADER");
    }

    @Test
    void 강퇴_목록은_최근에_강퇴한_순이고_비멤버는_볼_수_없다() throws Exception {
        kick(leader, member).andExpect(status().isNoContent());
        kick(leader, staff).andExpect(status().isNoContent());

        as(leader, get("/v1/clubs/{id}/kicked-members", club))
                .andExpect(jsonPath("$.content[*].userId", contains((int) staff, (int) member)));
        expect(as(outsider, get("/v1/clubs/{id}/kicked-members", club)), 403, "NOT_CLUB_STAFF");
    }

    @Test
    void 토큰이_없으면_401이고_없는_클럽이면_404다() throws Exception {
        MockHttpServletRequestBuilder[] anonymous = {
                delete("/v1/clubs/{id}", club), delete("/v1/clubs/{id}/members/{userId}", club, member),
                get("/v1/clubs/{id}/kicked-members", club),
                delete("/v1/clubs/{id}/kicked-members/{userId}", club, member),
                put("/v1/clubs/{id}/staff/{userId}", club, member),
                delete("/v1/clubs/{id}/staff/{userId}", club, member), put("/v1/clubs/{id}/leader", club)};
        for (MockHttpServletRequestBuilder request : anonymous) {
            mockMvc.perform(request).andExpect(status().isUnauthorized());
        }
        long none = 999999;
        MockHttpServletRequestBuilder[] missing = {
                get("/v1/clubs/{id}/members", none), delete("/v1/clubs/{id}/members/{userId}", none, member),
                get("/v1/clubs/{id}/kicked-members", none),
                delete("/v1/clubs/{id}/kicked-members/{userId}", none, member),
                put("/v1/clubs/{id}/staff/{userId}", none, member),
                delete("/v1/clubs/{id}/staff/{userId}", none, member),
                put("/v1/clubs/{id}/leader", none).contentType(MediaType.APPLICATION_JSON).content("{\"userId\":1}")};
        for (MockHttpServletRequestBuilder request : missing) {
            expect(as(leader, request), 404, "CLUB_NOT_FOUND");
        }
    }

    private ResultActions kick(long actor, long target) throws Exception {
        return as(actor, delete("/v1/clubs/{id}/members/{userId}", club, target));
    }

    private ResultActions handOver(long actor, long target) throws Exception {
        return as(actor, put("/v1/clubs/{id}/leader", club)
                .contentType(MediaType.APPLICATION_JSON).content("{\"userId\":" + target + "}"));
    }

    private ResultActions as(long userId, MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.header("Authorization", "Bearer " + tokenProvider.issueAccess(userId).value()));
    }

    private int count(String sql) {
        return jdbc.queryForObject(sql, Integer.class);
    }

    private static void expect(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }
}
