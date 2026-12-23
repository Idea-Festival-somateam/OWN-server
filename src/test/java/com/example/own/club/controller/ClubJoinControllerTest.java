package com.example.own.club.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.club.domain.ClubJoinRequest;
import com.example.own.club.domain.ClubJoinRequestStatus;
import com.example.own.club.domain.ClubJoinType;
import com.example.own.club.domain.ClubRole;
import com.example.own.club.repository.ClubJoinRequestRepository;
import com.example.own.event.EventPayload;
import com.example.own.event.EventPublisher;
import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.support.ClubRows;
import com.example.own.support.UserRows;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * contracts/api/09-club.md의 POST /v1/clubs/{clubId}/members와 DELETE /v1/clubs/{clubId}/members/me (PRD v2 BR-33, BR-36~39, BR-45).
 * 클럽장, 운영진, 멤버가 한 명씩 있는 클럽(정원 4)에서 시작한다. 남은 자리는 하나다.
 */
@SpringBootTest
@Transactional
class ClubJoinControllerTest {

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    JwtTokenProvider tokenProvider;

    @Autowired
    ClubJoinRequestRepository joinRequests;

    @Autowired
    EntityManager em;

    @MockitoBean
    EventPublisher events;

    MockMvc mvc;
    long leaderId;
    long staffId;
    long memberId;
    long userId;
    long clubId;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        leaderId = UserRows.insert(jdbc, "셔틀콕");
        staffId = UserRows.insert(jdbc, "운영진");
        memberId = UserRows.insert(jdbc, "멤버");
        userId = UserRows.insert(jdbc, "스매시");
        clubId = ClubRows.insert(jdbc, "Own Club", leaderId, 4, ClubJoinType.INSTANT);
        ClubRows.addMember(jdbc, clubId, staffId, ClubRole.STAFF);
        ClubRows.addMember(jdbc, clubId, memberId, ClubRole.MEMBER);
    }

    private ResultActions as(long userId, MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.header("Authorization", "Bearer " + tokenProvider.issueAccess(userId).value()));
    }

    private static void expectError(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }

    /** JDBC로 바꾸거나 읽기 전에, 서비스가 엔티티만 바꾼 값을 DB에 쓰고 캐시를 비운다. */
    private void sync() {
        em.flush();
        em.clear();
    }

    private int memberCount() {
        sync();
        int count = jdbc.queryForObject("select member_count from clubs where id = ?", Integer.class, clubId);
        // 저장해 둔 인원은 늘 멤버 줄 수와 같아야 한다
        assertThat(jdbc.queryForObject("select count(*) from club_members where club_id = ?", Integer.class, clubId))
                .isEqualTo(count);
        return count;
    }

    private boolean isMember(long userId) {
        sync();
        return jdbc.queryForObject("select count(*) from club_members where club_id = ? and user_id = ?", Integer.class,
                clubId, userId) == 1;
    }

    private ClubJoinRequestStatus statusOf(long requestId) {
        sync();
        return joinRequests.findById(requestId).orElseThrow().getStatus();
    }

    private long request(long userId, Instant createdAt) {
        return joinRequests.saveAndFlush(ClubJoinRequest.create(clubId, userId, createdAt)).getId();
    }

    private ResultActions join(long asUser) throws Exception {
        return as(asUser, post("/v1/clubs/{clubId}/members", clubId));
    }

    private ResultActions leave(long asUser) throws Exception {
        return as(asUser, delete("/v1/clubs/{clubId}/members/me", clubId));
    }

    private ResultActions detail(long asUser) throws Exception {
        return as(asUser, get("/v1/clubs/{clubId}", clubId));
    }

    private void change(ClubJoinType joinType, int capacity) {
        sync();
        jdbc.update("update clubs set join_type = ?, capacity = ? where id = ?", joinType.name(), capacity, clubId);
    }

    private int requestRows() {
        sync();
        return jdbc.queryForObject("select count(*) from club_join_requests where club_id = ? and user_id = ?",
                Integer.class, clubId, userId);
    }

    private static Instant expiredCreatedAt() {
        return Instant.now().minus(ClubJoinRequest.VALID_FOR).minusSeconds(1);
    }

    // ---------- 바로 가입 ----------

    @Test
    void 바로_가입_클럽이면_201과_함께_멤버가_되고_club_joined를_보낸다() throws Exception {
        join(userId)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$.clubId").value(clubId))
                .andExpect(jsonPath("$.result").value("JOINED"))
                .andExpect(jsonPath("$.myRole").value("MEMBER"))
                .andExpect(jsonPath("$.joinRequest").value(nullValue()));

        assertThat(isMember(userId)).isTrue();
        assertThat(memberCount()).isEqualTo(4);
        verify(events).publish(new EventPayload.ClubJoined(clubId, userId));
        detail(userId).andExpect(jsonPath("$.myRole").value("MEMBER"))
                .andExpect(jsonPath("$.memberCount").value(4))
                .andExpect(jsonPath("$.joinable").value(nullValue()));
    }

    @Test
    void 마지막_자리를_채운_사람이_다시_요청해도_200과_지금_상태를_준다() throws Exception {
        join(userId).andExpect(status().isCreated());

        join(userId).andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("JOINED"))
                .andExpect(jsonPath("$.myRole").value("MEMBER"));

        assertThat(memberCount()).isEqualTo(4);
        verify(events, times(1)).publish(any());
    }

    @Test
    void 이미_클럽장이나_운영진이면_그_역할을_그대로_준다() throws Exception {
        join(leaderId).andExpect(status().isOk()).andExpect(jsonPath("$.myRole").value("LEADER"));
        join(staffId).andExpect(status().isOk()).andExpect(jsonPath("$.myRole").value("STAFF"));

        assertThat(memberCount()).isEqualTo(3);
    }

    @Test
    void 정원이_찼으면_409_CLUB_FULL이고_아무것도_바뀌지_않는다() throws Exception {
        change(ClubJoinType.INSTANT, 3);

        expectError(join(userId), 409, "CLUB_FULL");

        assertThat(isMember(userId)).isFalse();
        assertThat(memberCount()).isEqualTo(3);
        verify(events, never()).publish(any());
    }

    @Test
    void 차단_관계인_사람이_있는_클럽에도_가입할_수_있다() throws Exception {
        jdbc.update("insert into blocks (blocked_at, blocked_id, blocker_id) values (now(), ?, ?)", userId, leaderId);
        jdbc.update("insert into blocks (blocked_at, blocked_id, blocker_id) values (now(), ?, ?)", memberId, userId);

        join(userId).andExpect(status().isCreated()).andExpect(jsonPath("$.result").value("JOINED"));

        assertThat(isMember(userId)).isTrue();
    }

    @Test
    void 한_사람이_여러_클럽에_가입할_수_있다() throws Exception {
        join(userId).andExpect(status().isCreated());
        long first = clubId;
        clubId = ClubRows.insert(jdbc, "Smash Club", leaderId, 30, ClubJoinType.INSTANT);
        join(userId).andExpect(status().isCreated());

        assertThat(isMember(userId)).isTrue();
        clubId = first;
        assertThat(isMember(userId)).isTrue();
    }

    // ---------- 승인 후 가입 ----------

    @Test
    void 승인_후_가입_클럽이면_7일짜리_신청이_만들어지고_아직_멤버가_아니다() throws Exception {
        change(ClubJoinType.APPROVAL, 4);

        String body = join(userId)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.clubId").value(clubId))
                .andExpect(jsonPath("$.result").value("REQUESTED"))
                .andExpect(jsonPath("$.myRole").value("NONE"))
                .andExpect(jsonPath("$.joinRequest.length()").value(4))
                .andExpect(jsonPath("$.joinRequest.requestId").isNumber())
                .andExpect(jsonPath("$.joinRequest.status").value("PENDING"))
                .andReturn().getResponse().getContentAsString();

        JsonNode request = JsonMapper.shared().readTree(body).get("joinRequest");
        OffsetDateTime createdAt = OffsetDateTime.parse(request.get("createdAt").asString());
        assertThat(OffsetDateTime.parse(request.get("expiresAt").asString())).isEqualTo(createdAt.plusDays(7));
        assertThat(createdAt.getOffset().getId()).isEqualTo("+09:00");
        assertThat(isMember(userId)).isFalse();
        assertThat(memberCount()).isEqualTo(3);
        verify(events, never()).publish(any());

        detail(userId).andExpect(jsonPath("$.myRole").value("NONE"))
                .andExpect(jsonPath("$.myJoinRequest.requestId").value(request.get("requestId").asLong()))
                .andExpect(jsonPath("$.myJoinRequest.status").value("PENDING"))
                .andExpect(jsonPath("$.joinable").value(nullValue()));
        // 남의 신청은 보이지 않는다
        detail(UserRows.insert(jdbc, "다른사람")).andExpect(jsonPath("$.myJoinRequest").value(nullValue()))
                .andExpect(jsonPath("$.joinable.available").value(true));
    }

    @Test
    void 이미_신청_중이면_200과_그_신청을_준다() throws Exception {
        change(ClubJoinType.APPROVAL, 4);
        long requestId = request(userId, Instant.now());

        join(userId).andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("REQUESTED"))
                .andExpect(jsonPath("$.joinRequest.requestId").value(requestId));

        assertThat(requestRows()).isEqualTo(1);
    }

    @Test
    void 정원이_차도_신청은_받는다() throws Exception {
        change(ClubJoinType.APPROVAL, 3);

        join(userId).andExpect(status().isCreated()).andExpect(jsonPath("$.result").value("REQUESTED"));
    }

    @ParameterizedTest
    @EnumSource(value = ClubJoinRequestStatus.class, names = {"REJECTED", "EXPIRED", "CANCELLED"})
    void 거절되거나_만료되거나_취소한_뒤에는_다시_신청할_수_있다(ClubJoinRequestStatus before) throws Exception {
        change(ClubJoinType.APPROVAL, 4);
        long old = finished(before);

        join(userId).andExpect(status().isCreated())
                .andExpect(jsonPath("$.joinRequest.requestId").value(not((int) old)));

        assertThat(statusOf(old)).isEqualTo(before);
        assertThat(requestRows()).isEqualTo(2);
    }

    private long finished(ClubJoinRequestStatus status) {
        ClubJoinRequest request = ClubJoinRequest.create(clubId, userId, Instant.now());
        switch (status) {
            case REJECTED -> request.reject();
            case EXPIRED -> request.expire();
            case CANCELLED -> request.cancel();
            default -> throw new IllegalArgumentException();
        }
        return joinRequests.saveAndFlush(request).getId();
    }

    @Test
    void 만료_작업이_아직_못_본_지난_신청이_있어도_새로_신청할_수_있다() throws Exception {
        change(ClubJoinType.APPROVAL, 4);
        long old = request(userId, expiredCreatedAt());
        detail(userId).andExpect(jsonPath("$.myJoinRequest").value(nullValue()))
                .andExpect(jsonPath("$.joinable.available").value(true));

        join(userId).andExpect(status().isCreated()).andExpect(jsonPath("$.joinRequest.status").value("PENDING"));

        assertThat(statusOf(old)).isEqualTo(ClubJoinRequestStatus.EXPIRED);
        assertThat(requestRows()).isEqualTo(2);
    }

    // ---------- 신청한 뒤 '바로 가입'으로 바뀐 클럽 (BR-36) ----------

    @Test
    void 신청_중에_바로_가입으로_바뀌면_가입을_다시_눌러_바로_들어오고_신청도_끝난다() throws Exception {
        long requestId = request(userId, Instant.now());
        detail(userId).andExpect(jsonPath("$.myJoinRequest.requestId").value(requestId))
                .andExpect(jsonPath("$.joinable.available").value(true));

        join(userId).andExpect(status().isCreated())
                .andExpect(jsonPath("$.result").value("JOINED"))
                .andExpect(jsonPath("$.joinRequest").value(nullValue()));

        assertThat(statusOf(requestId)).isEqualTo(ClubJoinRequestStatus.APPROVED);
        assertThat(memberCount()).isEqualTo(4);
        verify(events, times(1)).publish(new EventPayload.ClubJoined(clubId, userId));
        detail(userId).andExpect(jsonPath("$.myJoinRequest").value(nullValue()));
    }

    @Test
    void 신청_중에_바로_가입으로_바뀌었는데_정원이_찼으면_신청은_대기로_남는다() throws Exception {
        change(ClubJoinType.INSTANT, 3);
        long requestId = request(userId, Instant.now());

        expectError(join(userId), 409, "CLUB_FULL");

        assertThat(statusOf(requestId)).isEqualTo(ClubJoinRequestStatus.PENDING);
        detail(userId).andExpect(jsonPath("$.joinable.available").value(false))
                .andExpect(jsonPath("$.joinable.reason").value("CLUB_FULL"));
    }

    @Test
    void 지난_신청이_남은_채로_바로_가입하면_그_신청은_승인이_아니라_만료다() throws Exception {
        long requestId = request(userId, expiredCreatedAt());

        join(userId).andExpect(status().isCreated()).andExpect(jsonPath("$.result").value("JOINED"));

        assertThat(statusOf(requestId)).isEqualTo(ClubJoinRequestStatus.EXPIRED);
    }

    // ---------- 나가기 ----------

    @Test
    void 멤버와_운영진은_나갈_수_있고_club_left를_보낸다() throws Exception {
        leave(memberId).andExpect(status().isNoContent());
        leave(staffId).andExpect(status().isNoContent());

        assertThat(isMember(memberId)).isFalse();
        assertThat(isMember(staffId)).isFalse();
        assertThat(memberCount()).isEqualTo(1);
        verify(events).publish(new EventPayload.ClubLeft(clubId, memberId, EventPayload.LeaveReason.LEFT));
        verify(events).publish(new EventPayload.ClubLeft(clubId, staffId, EventPayload.LeaveReason.LEFT));
    }

    @Test
    void 나간_사람은_다시_가입할_수_있다() throws Exception {
        leave(memberId).andExpect(status().isNoContent());

        join(memberId).andExpect(status().isCreated()).andExpect(jsonPath("$.myRole").value("MEMBER"));

        assertThat(memberCount()).isEqualTo(3);
    }

    @Test
    void 클럽장은_멤버가_있든_혼자_남았든_409_CLUB_LEADER_CANNOT_LEAVE() throws Exception {
        expectError(leave(leaderId), 409, "CLUB_LEADER_CANNOT_LEAVE");
        leave(memberId);
        leave(staffId);
        expectError(leave(leaderId), 409, "CLUB_LEADER_CANNOT_LEAVE");

        assertThat(isMember(leaderId)).isTrue();
        verify(events, never()).publish(new EventPayload.ClubLeft(clubId, leaderId, EventPayload.LeaveReason.LEFT));
    }

    @Test
    void 멤버가_아니면_나갈_때_403_NOT_CLUB_MEMBER() throws Exception {
        expectError(leave(userId), 403, "NOT_CLUB_MEMBER");
        leave(memberId).andExpect(status().isNoContent());
        expectError(leave(memberId), 403, "NOT_CLUB_MEMBER");

        assertThat(memberCount()).isEqualTo(2);
    }

    // ---------- 공통 ----------

    @Test
    void 없는_클럽이면_404_CLUB_NOT_FOUND() throws Exception {
        clubId = Long.MAX_VALUE;

        expectError(join(userId), 404, "CLUB_NOT_FOUND");
        expectError(leave(userId), 404, "CLUB_NOT_FOUND");
    }

    @Test
    void 로그인하지_않으면_401() throws Exception {
        mvc.perform(post("/v1/clubs/{clubId}/members", clubId)).andExpect(status().isUnauthorized());
        mvc.perform(delete("/v1/clubs/{clubId}/members/me", clubId)).andExpect(status().isUnauthorized());
    }
}
