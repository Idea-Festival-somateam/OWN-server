package com.example.own.post.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.ai.service.AiCandidateFinder;
import com.example.own.club.domain.ClubJoinType;
import com.example.own.club.domain.ClubRole;
import com.example.own.event.EventPayload;
import com.example.own.event.EventPublisher;
import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.notification.service.NotificationMessage;
import com.example.own.notification.service.NotificationSender;
import com.example.own.support.ClubRows;
import com.example.own.support.GwangjuRegions;
import com.example.own.support.UserRows;
import com.example.own.user.domain.Level;
import com.example.own.user.domain.Sport;
import com.example.own.user.domain.SportPreference;
import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** 클럽 모집글: 작성 권한, 참가 자격, 관리 권한, 강퇴와 해체 (PRD v2 BR-29~31, BR-41, BR-46, BR-47, BR-113). */
@SpringBootTest
@Transactional
class ClubPostControllerTest {

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    JwtTokenProvider tokenProvider;

    @Autowired
    EntityManager em;

    @Autowired
    AiCandidateFinder aiCandidates;

    @MockitoBean
    EventPublisher events;

    @MockitoBean
    NotificationSender notifications;

    MockMvc mvc;
    long leader;
    long staff;
    long otherStaff;
    long member;
    long outsider;
    long clubId;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        leader = UserRows.insert(jdbc, "클럽장");
        staff = UserRows.insert(jdbc, "운영진");
        otherStaff = UserRows.insert(jdbc, "다른운영진");
        member = UserRows.insert(jdbc, "멤버");
        outsider = UserRows.insert(jdbc, "외부인");
        clubId = ClubRows.insert(jdbc, "북구셔틀콕", leader, 20, ClubJoinType.INSTANT);
        ClubRows.addMember(jdbc, clubId, staff, ClubRole.STAFF);
        ClubRows.addMember(jdbc, clubId, otherStaff, ClubRole.STAFF);
        ClubRows.addMember(jdbc, clubId, member, ClubRole.MEMBER);
    }

    // --- 작성 ---

    @Test
    void 운영진이_클럽_이름으로_쓰면_201과_club_joinScope를_준다() throws Exception {
        create(staff, clubFields("MEMBERS_ONLY"), "BADMINTON")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.club.clubId").value(clubId))
                .andExpect(jsonPath("$.club.name").value("북구셔틀콕"))
                .andExpect(jsonPath("$.joinScope").value("MEMBERS_ONLY"));
    }

    @Test
    void 개인_모집글은_club과_joinScope가_null이다() throws Exception {
        create(member, "", "BADMINTON")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.club").value(nullValue()))
                .andExpect(jsonPath("$.joinScope").value(nullValue()));
    }

    @Test
    void 멤버와_외부인은_클럽_이름으로_쓸_수_없다() throws Exception {
        rejected(create(member, clubFields("ANYONE"), "BADMINTON"), 403, "NOT_CLUB_STAFF");
        rejected(create(outsider, clubFields("ANYONE"), "BADMINTON"), 403, "NOT_CLUB_STAFF");
    }

    @Test
    void 종목이_클럽과_다르거나_참가_범위가_어긋나면_거절한다() throws Exception {
        rejected(create(leader, clubFields("ANYONE"), "TENNIS"), 400, "CLUB_SPORT_MISMATCH");
        rejected(create(leader, ", \"clubId\": " + clubId, "BADMINTON"), 400, "INVALID_REQUEST");
        rejected(create(leader, ", \"joinScope\": \"ANYONE\"", "BADMINTON"), 400, "INVALID_REQUEST");
        rejected(create(leader, ", \"clubId\": 999999, \"joinScope\": \"ANYONE\"", "BADMINTON"), 404, "CLUB_NOT_FOUND");
    }

    // --- 참가 ---

    @Test
    void 멤버만_글은_멤버만_참가할_수_있고_목록에는_보인다() throws Exception {
        long postId = clubPost(staff, "MEMBERS_ONLY");

        mvc.perform(as(get("/v1/posts"), outsider))
                .andExpect(jsonPath("$.content[0].postId").value(postId))
                .andExpect(jsonPath("$.content[0].club.clubId").value(clubId))
                .andExpect(jsonPath("$.content[0].joinScope").value("MEMBERS_ONLY"));
        mvc.perform(as(get("/v1/posts/" + postId), outsider))
                .andExpect(jsonPath("$.joinable.available").value(false))
                .andExpect(jsonPath("$.joinable.reason").value("CLUB_MEMBERS_ONLY"));
        rejected(join(postId, outsider), 403, "CLUB_MEMBERS_ONLY");
        join(postId, member).andExpect(status().isCreated());
    }

    @Test
    void 누구나_글은_외부인도_참가하지만_강퇴된_사람은_못_한다() throws Exception {
        long postId = clubPost(staff, "ANYONE");
        kick(leader, member);

        rejected(join(postId, member), 403, "CLUB_KICKED");
        join(postId, outsider).andExpect(status().isCreated());
    }

    @Test
    void 참가할_수_없는_글은_AI_후보에서_빠진다() throws Exception {
        long membersOnly = clubPost(staff, "MEMBERS_ONLY");
        long anyone = clubPost(staff, "ANYONE");

        assertThat(aiCandidates.find(outsider)).extracting("postId").containsExactly(anyone);
        assertThat(aiCandidates.find(member)).extracting("postId").containsExactlyInAnyOrder(membersOnly, anyone);
    }

    @Test
    void 참가할_수_없는_글은_조건_추천에서_빠진다() throws Exception {
        long membersOnly = clubPost(staff, "MEMBERS_ONLY");
        UserRows.insertRegions(jdbc, outsider, GwangjuRegions.BUK_GU);
        UserRows.insertSports(jdbc, outsider, new SportPreference(Sport.BADMINTON, null, Level.BEGINNER));
        em.clear();

        mvc.perform(as(get("/v1/recommendations"), outsider)).andExpect(jsonPath("$.totalElements").value(0));

        ClubRows.addMember(jdbc, clubId, outsider, ClubRole.MEMBER);
        em.clear();
        mvc.perform(as(get("/v1/recommendations"), outsider))
                .andExpect(jsonPath("$.content[0].post.postId").value(membersOnly));
    }

    // --- 연합 클럽 (PRD v2 BR-51, BR-53) ---

    @Test
    void 연합_클럽_멤버는_멤버만_글에_참가할_수_있고_상세에_viaAlliance가_나온다() throws Exception {
        long postId = clubPost(staff, "MEMBERS_ONLY");
        long anyone = clubPost(staff, "ANYONE");
        ally(outsider);

        mvc.perform(as(get("/v1/posts/" + postId), outsider))
                .andExpect(jsonPath("$.joinable.available").value(true))
                .andExpect(jsonPath("$.viaAlliance").value(true));
        // 그 클럽 멤버, 누구나 글, 로그인하지 않은 사람은 false다
        mvc.perform(as(get("/v1/posts/" + postId), member)).andExpect(jsonPath("$.viaAlliance").value(false));
        mvc.perform(as(get("/v1/posts/" + anyone), outsider)).andExpect(jsonPath("$.viaAlliance").value(false));
        mvc.perform(get("/v1/posts/" + postId)).andExpect(jsonPath("$.viaAlliance").value(false));
        assertThat(aiCandidates.find(outsider)).extracting("postId").containsExactlyInAnyOrder(postId, anyone);
        join(postId, outsider).andExpect(status().isCreated());
    }

    @Test
    void 연합이_풀리면_새로_참가할_수_없고_확정된_참가는_그대로다() throws Exception {
        long postId = clubPost(staff, "MEMBERS_ONLY");
        long allied = UserRows.insert(jdbc, "연합멤버");
        long otherClub = ally(outsider);
        ClubRows.addMember(jdbc, otherClub, allied, ClubRole.MEMBER);
        join(postId, allied).andExpect(status().isCreated());
        long allianceId = jdbc.queryForObject("select id from club_alliances where club_b_id = ?", Long.class, otherClub);

        mvc.perform(as(delete("/v1/clubs/" + clubId + "/alliances/" + allianceId), leader))
                .andExpect(status().isNoContent());

        rejected(join(postId, outsider), 403, "CLUB_MEMBERS_ONLY");
        mvc.perform(as(get("/v1/posts/" + postId), outsider))
                .andExpect(jsonPath("$.joinable.reason").value("CLUB_MEMBERS_ONLY"))
                .andExpect(jsonPath("$.viaAlliance").value(false));
        mvc.perform(as(get("/v1/posts/" + postId), allied))
                .andExpect(jsonPath("$.myParticipation").value("CONFIRMED"));
    }

    @Test
    void 강퇴된_사람은_연합_클럽_멤버여도_참가할_수_없다() throws Exception {
        long postId = clubPost(staff, "MEMBERS_ONLY");
        kick(leader, member);
        ally(member);

        rejected(join(postId, member), 403, "CLUB_KICKED");
        mvc.perform(as(get("/v1/posts/" + postId), member)).andExpect(jsonPath("$.viaAlliance").value(false));
    }

    // --- 관리 ---

    @Test
    void 클럽장과_작성자만_고칠_수_있다() throws Exception {
        long postId = clubPost(staff, "ANYONE");

        edit(postId, staff).andExpect(status().isOk());
        edit(postId, leader).andExpect(status().isOk());
        rejected(edit(postId, otherStaff), 403, "NOT_POST_AUTHOR");
        rejected(edit(postId, member), 403, "NOT_POST_AUTHOR");
    }

    @Test
    void 운영진에서_해제된_작성자는_고칠_수_없다() throws Exception {
        long postId = clubPost(staff, "ANYONE");
        sql("update club_members set role = 'MEMBER' where club_id = ? and user_id = ?", clubId, staff);

        rejected(edit(postId, staff), 403, "NOT_POST_AUTHOR");
        edit(postId, leader).andExpect(status().isOk());
    }

    @Test
    void 클럽장이_남의_글을_일정_변경하고_취소할_수_있다() throws Exception {
        long postId = clubPost(staff, "ANYONE");
        join(postId, member).andExpect(status().isCreated());
        OffsetDateTime start = start().plusDays(1);

        mvc.perform(as(patch("/v1/posts/" + postId + "/schedule"), leader).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"startAt": "%s", "endAt": "%s", "region": "%s", "place": "체육관"}
                                """.formatted(start, start.plusHours(2), GwangjuRegions.BUK_GU.code())))
                .andExpect(status().isOk());
        mvc.perform(as(post("/v1/posts/" + postId + "/cancel"), leader))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        // 활동 내역은 작성자의 것이다
        assertThat(count("select count(*) from activities where type = 'POST_CANCELLED' and user_id = " + staff))
                .isEqualTo(1);
    }

    @Test
    void 참가자가_없으면_클럽장이_삭제할_수_있다() throws Exception {
        long postId = clubPost(staff, "ANYONE");

        rejected(mvc.perform(as(delete("/v1/posts/" + postId), otherStaff)), 403, "NOT_POST_AUTHOR");
        mvc.perform(as(delete("/v1/posts/" + postId), leader)).andExpect(status().isNoContent());
    }

    // --- 강퇴와 해체 ---

    @Test
    void 강퇴하면_시작_전_확정_참가가_취소되고_다시_모집한다() throws Exception {
        long postId = clubPost(staff, "MEMBERS_ONLY", 2);
        join(postId, member).andExpect(status().isCreated());

        kick(leader, member);

        mvc.perform(as(get("/v1/posts/" + postId), leader))
                .andExpect(jsonPath("$.confirmedCount").value(1))
                .andExpect(jsonPath("$.status").value("OPEN"));
        em.flush();
        assertThat(count("select count(*) from participations where status = 'CANCELLED' and user_id = " + member))
                .isEqualTo(1);
        org.mockito.Mockito.verify(events).publish(
                new EventPayload.ParticipationCancelled(postId, member, EventPayload.CancelReason.KICKED));
        // 강퇴 알림에 같이 취소된 모임 수도 적는다 (PRD v2 BR-108)
        org.mockito.Mockito.verify(notifications).send(
                NotificationMessage.clubKicked(member, clubId, clubName(), 1));
    }

    private String clubName() {
        return jdbc.queryForObject("select name from clubs where id = ?", String.class, clubId);
    }

    @Test
    void 이미_시작한_모임과_개인_모집글의_참가는_강퇴해도_그대로다() throws Exception {
        long started = clubPost(staff, "ANYONE");
        join(started, member).andExpect(status().isCreated());
        long personal = postId(create(staff, "", "BADMINTON"));
        join(personal, member).andExpect(status().isCreated());
        sql("update posts set start_at = '2020-01-01 00:00:00', deadline_at = '2020-01-01 00:00:00' where id = ?", started);

        kick(leader, member);

        em.flush();
        assertThat(count("select count(*) from participations where status = 'CONFIRMED' and user_id = " + member))
                .isEqualTo(2);
    }

    @Test
    void 끝나지_않은_클럽_모집글이_있으면_해체할_수_없다() throws Exception {
        long postId = clubPost(staff, "ANYONE");

        rejected(mvc.perform(as(delete("/v1/clubs/" + clubId), leader)), 409, "CLUB_HAS_ACTIVE_POSTS");

        sql("update posts set start_at = '2020-01-01 00:00:00', end_at = '2020-01-01 02:00:00' where id = ?", postId);
        mvc.perform(as(delete("/v1/clubs/" + clubId), leader)).andExpect(status().isNoContent());
        em.flush();
        em.clear();
        // 끝난 글은 남고, 클럽은 null이다
        mvc.perform(get("/v1/posts/" + postId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.club").value(nullValue()));
    }

    @Test
    void 마감_뒤에_강퇴하면_참가는_취소되고_다시_모집하지_않는다() throws Exception {
        long postId = clubPost(staff, "ANYONE", 2);
        join(postId, member).andExpect(status().isCreated());
        sql("update posts set deadline_at = '2020-01-01 00:00:00' where id = ?", postId);

        kick(leader, member);

        mvc.perform(as(get("/v1/posts/" + postId), leader))
                .andExpect(jsonPath("$.confirmedCount").value(1))
                .andExpect(jsonPath("$.status").value("CLOSED"));
    }

    @Test
    void 강퇴를_풀면_다시_참가할_수_있다() throws Exception {
        long postId = clubPost(staff, "ANYONE");
        kick(leader, member);
        mvc.perform(as(get("/v1/posts/" + postId), member))
                .andExpect(jsonPath("$.joinable.reason").value("CLUB_KICKED"));
        assertThat(aiCandidates.find(member)).isEmpty();

        mvc.perform(as(delete("/v1/clubs/" + clubId + "/kicked-members/" + member), leader))
                .andExpect(status().isNoContent());

        join(postId, member).andExpect(status().isCreated());
    }

    @Test
    void 스스로_나간_사람의_확정_참가는_그대로다() throws Exception {
        long postId = clubPost(staff, "MEMBERS_ONLY");
        join(postId, member).andExpect(status().isCreated());

        mvc.perform(as(delete("/v1/clubs/" + clubId + "/members/me"), member)).andExpect(status().isNoContent());

        em.flush();
        assertThat(count("select count(*) from participations where status = 'CONFIRMED' and user_id = " + member))
                .isEqualTo(1);
    }

    @Test
    void 강퇴된_작성자는_고칠_수_없다() throws Exception {
        long postId = clubPost(staff, "ANYONE");
        kick(leader, staff);

        rejected(edit(postId, staff), 403, "NOT_POST_AUTHOR");
    }

    @Test
    void 모집_완료_글이_있어도_해체할_수_없고_취소한_글만_있으면_할_수_있다() throws Exception {
        long postId = clubPost(staff, "ANYONE", 2);
        join(postId, member).andExpect(status().isCreated());
        rejected(mvc.perform(as(delete("/v1/clubs/" + clubId), leader)), 409, "CLUB_HAS_ACTIVE_POSTS");

        mvc.perform(as(post("/v1/posts/" + postId + "/cancel"), leader)).andExpect(status().isOk());

        mvc.perform(as(delete("/v1/clubs/" + clubId), leader)).andExpect(status().isNoContent());
    }

    // --- 도우미 ---

    /** 그 사람이 클럽장인 새 클럽을 만들어 북구셔틀콕과 연합시킨다 */
    private long ally(long otherLeader) {
        em.flush();
        long otherClub = ClubRows.insert(jdbc, "연합클럽", otherLeader, 20, ClubJoinType.INSTANT);
        jdbc.update("insert into club_alliances (club_a_id, club_b_id, allied_at) values (?, ?, '2026-12-20 00:00:00')",
                clubId, otherClub);
        em.clear();
        return otherClub;
    }

    private String clubFields(String scope) {
        return ", \"clubId\": " + clubId + ", \"joinScope\": \"" + scope + "\"";
    }

    private static OffsetDateTime start() {
        return OffsetDateTime.now().plusDays(3).truncatedTo(ChronoUnit.SECONDS);
    }

    private ResultActions create(long userId, String extra, String sport) throws Exception {
        return create(userId, extra, sport, 6);
    }

    private ResultActions create(long userId, String extra, String sport, int capacity) throws Exception {
        OffsetDateTime start = start();
        ResultActions result = mvc.perform(as(post("/v1/posts"), userId).contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"title": "정기 모임", "sport": "%s", "region": "%s", "place": "체육관", "startAt": "%s",
                         "endAt": "%s", "capacity": %d, "description": "같이 해요"%s}
                        """.formatted(sport, GwangjuRegions.BUK_GU.code(), start, start.plusHours(2), capacity, extra)));
        return result;
    }

    private long clubPost(long author, String scope) throws Exception {
        return clubPost(author, scope, 6);
    }

    private long clubPost(long author, String scope, int capacity) throws Exception {
        return postId(create(author, clubFields(scope), "BADMINTON", capacity));
    }

    private long postId(ResultActions created) throws Exception {
        String body = created.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.postId")).longValue();
    }

    private ResultActions join(long postId, long userId) throws Exception {
        return mvc.perform(as(post("/v1/posts/" + postId + "/participations"), userId));
    }

    private ResultActions edit(long postId, long userId) throws Exception {
        return mvc.perform(as(patch("/v1/posts/" + postId), userId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\": \"새 제목\"}"));
    }

    private void kick(long actor, long target) throws Exception {
        mvc.perform(as(delete("/v1/clubs/" + clubId + "/members/" + target), actor)).andExpect(status().isNoContent());
    }

    private MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, long userId) {
        return request.header("Authorization", "Bearer " + tokenProvider.issueAccess(userId).value());
    }

    private static void rejected(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }

    private void sql(String sql, Object... args) {
        em.flush();
        jdbc.update(sql, args);
        em.clear();
    }

    private int count(String sql) {
        return jdbc.queryForObject(sql, Integer.class);
    }
}
