package com.example.own.club.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.club.domain.ClubJoinType;
import com.example.own.club.domain.ClubRole;
import com.example.own.event.EventPayload;
import com.example.own.event.EventPublisher;
import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.notification.domain.NotificationType;
import com.example.own.notification.service.NotificationMessage;
import com.example.own.notification.service.NotificationSender;
import com.example.own.support.ClubRows;
import com.example.own.support.UserRows;
import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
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

/** contracts/api/09-club.md '연합'과 역할 변경·해체 때 연합 채팅방에 보내는 이벤트 (PRD v2 BR-50~53). */
@SpringBootTest
@Transactional
class ClubAllianceControllerTest {

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    EntityManager em;

    @Autowired
    JwtTokenProvider tokenProvider;

    @MockitoBean
    EventPublisher events;

    @MockitoBean
    NotificationSender notifications;

    MockMvc mvc;
    long leaderA;
    long staffA;
    long memberA;
    long leaderB;
    long staffB;
    long clubA;
    long clubB;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        leaderA = UserRows.insert(jdbc, "에이장");
        staffA = UserRows.insert(jdbc, "에이운영");
        memberA = UserRows.insert(jdbc, "에이멤버");
        leaderB = UserRows.insert(jdbc, "비장");
        staffB = UserRows.insert(jdbc, "비운영");
        clubA = ClubRows.insert(jdbc, "에이클럽", leaderA, 20, ClubJoinType.INSTANT);
        ClubRows.addMember(jdbc, clubA, staffA, ClubRole.STAFF);
        ClubRows.addMember(jdbc, clubA, memberA, ClubRole.MEMBER);
        clubB = ClubRows.insert(jdbc, "비클럽", leaderB, 20, ClubJoinType.INSTANT);
        ClubRows.addMember(jdbc, clubB, staffB, ClubRole.STAFF);
    }

    // --- 요청 ---

    @Test
    void 요청하면_201과_상대_클럽을_주고_상대_클럽장에게_알린다() throws Exception {
        request(leaderA, clubA, clubB).andExpect(status().isCreated())
                .andExpect(jsonPath("$.length()").value(5))
                .andExpect(jsonPath("$.requestId").isNumber())
                .andExpect(jsonPath("$.club.clubId").value(clubB))
                .andExpect(jsonPath("$.club.name").value("비클럽"))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.createdAt").exists())
                .andExpect(jsonPath("$.expiresAt").exists());

        assertThat(sent()).singleElement().satisfies(message -> {
            assertThat(message.type()).isEqualTo(NotificationType.ALLIANCE_REQUESTED);
            assertThat(message.userId()).isEqualTo(leaderB);
            assertThat(message.clubId()).isEqualTo(clubB);
            assertThat(message.body()).startsWith("에이클럽이 연합을 요청했어요.");
        });
    }

    @Test
    void 요청은_클럽장만_하고_자기_클럽이나_없는_클럽에는_못_한다() throws Exception {
        expect(request(staffA, clubA, clubB), 403, "NOT_CLUB_LEADER");
        expect(request(leaderB, clubA, clubB), 403, "NOT_CLUB_LEADER");
        expect(request(leaderA, clubA, clubA), 400, "CANNOT_ALLY_SELF");
        expect(request(leaderA, clubA, 999999), 404, "CLUB_NOT_FOUND");
        expect(request(leaderA, 999999, clubB), 404, "CLUB_NOT_FOUND");
        expect(as(leaderA, post("/v1/clubs/{id}/alliance-requests", clubA)
                .contentType(MediaType.APPLICATION_JSON).content("{}")), 400, "INVALID_REQUEST");
    }

    @Test
    void 어느_쪽이_보냈든_대기_중이면_또_요청할_수_없고_연합한_뒤에도_못_한다() throws Exception {
        long requestId = requestId(request(leaderA, clubA, clubB));

        expect(request(leaderA, clubA, clubB), 409, "ALLIANCE_REQUEST_ALREADY_PENDING");
        expect(request(leaderB, clubB, clubA), 409, "ALLIANCE_REQUEST_ALREADY_PENDING");

        accept(leaderB, clubB, requestId).andExpect(status().isOk());
        expect(request(leaderA, clubA, clubB), 409, "ALREADY_ALLIED");
        expect(request(leaderB, clubB, clubA), 409, "ALREADY_ALLIED");
    }

    @Test
    void 거절되거나_만료되면_다시_요청할_수_있고_보낸_목록에_기록이_남는다() throws Exception {
        long rejected = requestId(request(leaderA, clubA, clubB));
        reject(leaderB, clubB, rejected).andExpect(status().isOk())
                .andExpect(jsonPath("$.requestId").value(rejected))
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.allianceId").value(nullValue()));

        long expired = requestId(request(leaderA, clubA, clubB));
        expireRequest(expired);
        requests(leaderB, clubB, "RECEIVED").andExpect(jsonPath("$.totalElements").value(0));
        expect(accept(leaderB, clubB, expired), 409, "ALLIANCE_REQUEST_NOT_PENDING");
        expect(reject(leaderB, clubB, expired), 409, "ALLIANCE_REQUEST_NOT_PENDING");
        requests(leaderA, clubA, "SENT").andExpect(jsonPath("$.content[0].status").value("EXPIRED"));

        long again = requestId(request(leaderB, clubB, clubA));
        requests(leaderA, clubA, "SENT")
                .andExpect(jsonPath("$.content[*].requestId", contains((int) expired, (int) rejected)))
                .andExpect(jsonPath("$.content[*].status", contains("EXPIRED", "REJECTED")))
                .andExpect(jsonPath("$.content[0].club.clubId").value(clubB));
        // direction을 안 보내면 받은 요청이다
        as(leaderA, get("/v1/clubs/{id}/alliance-requests", clubA))
                .andExpect(jsonPath("$.content[*].requestId", contains((int) again)))
                .andExpect(jsonPath("$.content[0].club.clubId").value(clubB))
                .andExpect(jsonPath("$.content[0].status").value("PENDING"));
    }

    @Test
    void 요청_목록과_처리는_받은_클럽의_클럽장만_한다() throws Exception {
        long requestId = requestId(request(leaderA, clubA, clubB));

        expect(requests(staffB, clubB, "RECEIVED"), 403, "NOT_CLUB_LEADER");
        expect(as(leaderB, get("/v1/clubs/{id}/alliance-requests", clubB).param("direction", "BOTH")),
                400, "INVALID_REQUEST");
        expect(accept(staffB, clubB, requestId), 403, "NOT_CLUB_LEADER");
        // 보낸 쪽은 자기 요청을 수락하거나 거절할 수 없다
        expect(accept(leaderA, clubA, requestId), 404, "ALLIANCE_REQUEST_NOT_FOUND");
        expect(reject(leaderA, clubA, requestId), 404, "ALLIANCE_REQUEST_NOT_FOUND");
        expect(accept(leaderB, clubB, 999999), 404, "ALLIANCE_REQUEST_NOT_FOUND");
    }

    // --- 수락과 목록 ---

    @Test
    void 수락하면_연합이_되고_두_클럽의_운영진을_담은_이벤트와_알림이_나간다() throws Exception {
        // 두 클럽을 모두 운영하는 사람은 한 번만 담긴다
        ClubRows.addMember(jdbc, clubB, staffA, ClubRole.STAFF);
        long requestId = requestId(request(leaderA, clubA, clubB));
        Mockito.clearInvocations(notifications);

        ResultActions accepted = accept(leaderB, clubB, requestId).andExpect(status().isOk())
                .andExpect(jsonPath("$.requestId").value(requestId))
                .andExpect(jsonPath("$.status").value("ACCEPTED"));
        long allianceId = number(accepted, "$.allianceId");

        assertThat(published()).containsExactly(new EventPayload.AllianceCreated(allianceId, List.of(clubA, clubB),
                List.of(leaderA, staffA, leaderB, staffB)));
        assertThat(sent()).singleElement().satisfies(message -> {
            assertThat(message.type()).isEqualTo(NotificationType.ALLIANCE_ACCEPTED);
            assertThat(message.userId()).isEqualTo(leaderA);
            assertThat(message.clubId()).isEqualTo(clubA);
        });
        expect(accept(leaderB, clubB, requestId), 409, "ALLIANCE_REQUEST_NOT_PENDING");
        // 목록은 로그인하지 않아도 보고, 어느 쪽에서 봐도 상대 클럽이 나온다
        mvc.perform(get("/v1/clubs/{id}/alliances", clubA)).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].allianceId").value(allianceId))
                .andExpect(jsonPath("$.content[0].club.clubId").value(clubB))
                .andExpect(jsonPath("$.content[0].alliedAt").exists());
        mvc.perform(get("/v1/clubs/{id}/alliances", clubB))
                .andExpect(jsonPath("$.content[0].club.clubId").value(clubA));
        expect(mvc.perform(get("/v1/clubs/{id}/alliances", 999999)), 404, "CLUB_NOT_FOUND");
    }

    // --- 풀기 ---

    @Test
    void 어느_쪽_클럽장이든_풀_수_있고_다시_맺으면_새_연합이다() throws Exception {
        long allianceId = ally();

        expect(end(staffA, clubA, allianceId), 403, "NOT_CLUB_LEADER");
        long clubC = ClubRows.insert(jdbc, "씨클럽", memberA, 20, ClubJoinType.INSTANT);
        expect(end(memberA, clubC, allianceId), 404, "ALLIANCE_NOT_FOUND");

        end(leaderB, clubB, allianceId).andExpect(status().isNoContent());

        assertThat(published()).containsExactly(new EventPayload.AllianceEnded(allianceId));
        assertThat(sent()).singleElement().satisfies(message -> {
            assertThat(message.type()).isEqualTo(NotificationType.ALLIANCE_ENDED);
            assertThat(message.userId()).isEqualTo(leaderA);
            assertThat(message.clubId()).isEqualTo(clubA);
        });
        expect(end(leaderA, clubA, allianceId), 404, "ALLIANCE_NOT_FOUND");
        mvc.perform(get("/v1/clubs/{id}/alliances", clubA)).andExpect(jsonPath("$.totalElements").value(0));
        assertThat(ally()).isNotEqualTo(allianceId);
    }

    // --- 역할 변경 ---

    @Test
    void 운영진을_지정하고_해제하면_연합_방에_들어가고_빠진다() throws Exception {
        long allianceId = ally();

        for (int i = 0; i < 2; i++) {
            as(leaderA, put("/v1/clubs/{id}/staff/{userId}", clubA, memberA)).andExpect(status().isOk());
        }
        for (int i = 0; i < 2; i++) {
            as(leaderA, delete("/v1/clubs/{id}/staff/{userId}", clubA, memberA)).andExpect(status().isOk());
        }

        assertThat(published()).containsExactly(new EventPayload.AllianceJoined(allianceId, memberA),
                new EventPayload.AllianceLeft(allianceId, memberA));
    }

    @Test
    void 클럽장을_넘기면_원래_클럽장은_빠지고_운영진이던_새_클럽장은_그대로다() throws Exception {
        long allianceId = ally();

        handOver(leaderA, staffA);
        assertThat(published()).containsExactly(new EventPayload.AllianceLeft(allianceId, leaderA));

        Mockito.clearInvocations(events);
        handOver(staffA, memberA);
        assertThat(published()).containsExactly(new EventPayload.AllianceLeft(allianceId, staffA),
                new EventPayload.AllianceJoined(allianceId, memberA));
    }

    @Test
    void 운영진을_강퇴하거나_운영진이_나가면_빠지고_일반_멤버는_이벤트가_없다() throws Exception {
        long other = UserRows.insert(jdbc, "운영둘");
        ClubRows.addMember(jdbc, clubA, other, ClubRole.STAFF);
        long allianceId = ally();

        as(leaderA, delete("/v1/clubs/{id}/members/{userId}", clubA, staffA)).andExpect(status().isNoContent());
        as(other, delete("/v1/clubs/{id}/members/me", clubA)).andExpect(status().isNoContent());
        as(leaderA, delete("/v1/clubs/{id}/members/{userId}", clubA, memberA)).andExpect(status().isNoContent());

        assertThat(published()).filteredOn(event -> event instanceof EventPayload.AllianceLeft)
                .containsExactly(new EventPayload.AllianceLeft(allianceId, staffA),
                        new EventPayload.AllianceLeft(allianceId, other));
    }

    @Test
    void 상대_클럽에서도_운영하는_사람은_한쪽에서_바뀌어도_방에_남는다() throws Exception {
        ally();
        ClubRows.addMember(jdbc, clubB, staffA, ClubRole.STAFF);
        ClubRows.addMember(jdbc, clubA, staffB, ClubRole.MEMBER);

        as(leaderA, delete("/v1/clubs/{id}/staff/{userId}", clubA, staffA)).andExpect(status().isOk());
        as(leaderA, put("/v1/clubs/{id}/staff/{userId}", clubA, staffB)).andExpect(status().isOk());

        assertThat(published()).isEmpty();
    }

    // --- 해체 ---

    @Test
    void 해체하면_연합이_모두_풀리고_요청이_없어지며_상대_클럽장에게_알린다() throws Exception {
        long allianceId = ally();
        long clubC = ClubRows.insert(jdbc, "씨클럽", memberA, 20, ClubJoinType.INSTANT);
        long clubD = ClubRows.insert(jdbc, "디클럽", staffB, 20, ClubJoinType.INSTANT);
        request(leaderA, clubA, clubC).andExpect(status().isCreated());
        request(staffB, clubD, clubA).andExpect(status().isCreated());
        Mockito.clearInvocations(events, notifications);

        as(leaderA, delete("/v1/clubs/{id}", clubA)).andExpect(status().isNoContent());

        assertThat(published()).containsExactly(new EventPayload.AllianceEnded(allianceId),
                new EventPayload.ClubDisbanded(clubA));
        assertThat(sent()).singleElement().satisfies(message -> {
            assertThat(message.type()).isEqualTo(NotificationType.ALLIANCE_ENDED);
            assertThat(message.userId()).isEqualTo(leaderB);
            assertThat(message.clubId()).isEqualTo(clubB);
        });
        em.flush();
        assertThat(jdbc.queryForObject("select count(*) from club_alliances", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from club_alliance_requests", Integer.class)).isZero();
        requests(memberA, clubC, "RECEIVED").andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void 목록_말고는_토큰이_없으면_401이다() throws Exception {
        MockHttpServletRequestBuilder[] anonymous = {
                delete("/v1/clubs/{id}/alliances/{allianceId}", clubA, 1),
                post("/v1/clubs/{id}/alliance-requests", clubA), get("/v1/clubs/{id}/alliance-requests", clubA),
                post("/v1/clubs/{id}/alliance-requests/{requestId}/accept", clubA, 1),
                post("/v1/clubs/{id}/alliance-requests/{requestId}/reject", clubA, 1)};
        for (MockHttpServletRequestBuilder request : anonymous) {
            mvc.perform(request).andExpect(status().isUnauthorized());
        }
    }

    // --- 도우미 ---

    /** A가 요청하고 B가 수락한다. 여기까지의 이벤트와 알림 기록은 비운다 */
    private long ally() throws Exception {
        long requestId = requestId(request(leaderA, clubA, clubB));
        long allianceId = number(accept(leaderB, clubB, requestId), "$.allianceId");
        Mockito.clearInvocations(events, notifications);
        return allianceId;
    }

    private void expireRequest(long requestId) {
        em.flush();
        em.clear();
        jdbc.update("update club_alliance_requests set expires_at = '2020-01-01 00:00:00' where id = ?", requestId);
    }

    private ResultActions request(long actor, long club, long target) throws Exception {
        return as(actor, post("/v1/clubs/{id}/alliance-requests", club)
                .contentType(MediaType.APPLICATION_JSON).content("{\"targetClubId\":" + target + "}"));
    }

    private ResultActions requests(long actor, long club, String direction) throws Exception {
        return as(actor, get("/v1/clubs/{id}/alliance-requests", club).param("direction", direction));
    }

    private ResultActions accept(long actor, long club, long requestId) throws Exception {
        return as(actor, post("/v1/clubs/{id}/alliance-requests/{requestId}/accept", club, requestId));
    }

    private ResultActions reject(long actor, long club, long requestId) throws Exception {
        return as(actor, post("/v1/clubs/{id}/alliance-requests/{requestId}/reject", club, requestId));
    }

    private ResultActions end(long actor, long club, long allianceId) throws Exception {
        return as(actor, delete("/v1/clubs/{id}/alliances/{allianceId}", club, allianceId));
    }

    private void handOver(long actor, long target) throws Exception {
        as(actor, put("/v1/clubs/{id}/leader", clubA).contentType(MediaType.APPLICATION_JSON)
                .content("{\"userId\":" + target + "}")).andExpect(status().isOk());
    }

    private ResultActions as(long userId, MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.header("Authorization", "Bearer " + tokenProvider.issueAccess(userId).value()));
    }

    private List<EventPayload> published() {
        return Mockito.mockingDetails(events).getInvocations().stream()
                .map(call -> (EventPayload) call.getArgument(0)).toList();
    }

    private List<NotificationMessage> sent() {
        return Mockito.mockingDetails(notifications).getInvocations().stream()
                .map(call -> (NotificationMessage) call.getArgument(0)).toList();
    }

    private static long requestId(ResultActions result) throws Exception {
        return number(result, "$.requestId");
    }

    private static long number(ResultActions result, String path) throws Exception {
        return ((Number) JsonPath.read(result.andReturn().getResponse().getContentAsString(), path)).longValue();
    }

    private static void expect(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }
}
