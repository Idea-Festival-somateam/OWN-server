package com.example.own.club.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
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
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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

/**
 * contracts/api/09-club.md의 가입 신청 목록, 승인, 거절, 취소 (PRD v2 BR-33, BR-38, BR-43).
 * 클럽장, 운영진, 멤버가 한 명씩 있는 '승인 후 가입' 클럽(정원 4)에 스매시의 신청이 하나 있다.
 */
@SpringBootTest
@Transactional
class ClubJoinRequestControllerTest {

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
    long requestId;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        leaderId = UserRows.insert(jdbc, "셔틀콕");
        staffId = UserRows.insert(jdbc, "운영진");
        memberId = UserRows.insert(jdbc, "멤버");
        userId = UserRows.insert(jdbc, "스매시");
        clubId = ClubRows.insert(jdbc, "Own Club", leaderId, 4, ClubJoinType.APPROVAL);
        ClubRows.addMember(jdbc, clubId, staffId, ClubRole.STAFF);
        ClubRows.addMember(jdbc, clubId, memberId, ClubRole.MEMBER);
        requestId = request(userId, Instant.now().minus(Duration.ofHours(2)));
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

    private ResultActions list(long asUser) throws Exception {
        return as(asUser, get("/v1/clubs/{clubId}/join-requests", clubId));
    }

    private ResultActions approve(long asUser, long request) throws Exception {
        return as(asUser, post("/v1/clubs/{clubId}/join-requests/{requestId}/approve", clubId, request));
    }

    private ResultActions reject(long asUser, long request) throws Exception {
        return as(asUser, post("/v1/clubs/{clubId}/join-requests/{requestId}/reject", clubId, request));
    }

    private ResultActions cancel(long asUser) throws Exception {
        return as(asUser, delete("/v1/clubs/{clubId}/join-requests/me", clubId));
    }

    private long expiredRequest(long user) {
        return request(user, Instant.now().minus(ClubJoinRequest.VALID_FOR).minusSeconds(1));
    }

    /** 다른 클럽에 온 스매시의 신청 */
    private long requestOfOtherClub() {
        long otherClub = ClubRows.insert(jdbc, "Smash Club", memberId, 30, ClubJoinType.APPROVAL);
        return joinRequests.saveAndFlush(ClubJoinRequest.create(otherClub, userId, Instant.now())).getId();
    }

    private long finished(ClubJoinRequestStatus status) {
        ClubJoinRequest request = ClubJoinRequest.create(clubId, UserRows.insert(jdbc, "처리된사람"), Instant.now());
        switch (status) {
            case APPROVED -> request.approve();
            case REJECTED -> request.reject();
            case EXPIRED -> request.expire();
            case CANCELLED -> request.cancel();
            default -> throw new IllegalArgumentException();
        }
        return joinRequests.saveAndFlush(request).getId();
    }

    // ---------- 목록 ----------

    @Test
    void 대기_중인_신청만_먼저_신청한_순으로_보인다() throws Exception {
        long second = request(UserRows.insert(jdbc, "둘째"), Instant.now().minus(Duration.ofHours(1)));
        expiredRequest(UserRows.insert(jdbc, "지난신청"));
        finished(ClubJoinRequestStatus.REJECTED);
        requestOfOtherClub();

        for (long viewer : List.of(leaderId, staffId)) {
            list(viewer).andExpect(status().isOk())
                    .andExpect(jsonPath("$.content[*].requestId").value(contains((int) requestId, (int) second)))
                    .andExpect(jsonPath("$.content[0].length()").value(4))
                    .andExpect(jsonPath("$.content[0].user.userId").value(userId))
                    .andExpect(jsonPath("$.content[0].user.nickname").value("스매시"))
                    .andExpect(jsonPath("$.content[0].user.profileImageUrl").value(nullValue()))
                    .andExpect(jsonPath("$.content[0].createdAt").value(endsWith("+09:00")))
                    .andExpect(jsonPath("$.content[0].expiresAt").value(endsWith("+09:00")))
                    .andExpect(jsonPath("$.totalElements").value(2))
                    .andExpect(jsonPath("$.size").value(20))
                    .andExpect(jsonPath("$.hasNext").value(false));
        }
    }

    @Test
    void 신청한_회원이_DB에_없으면_그_신청만_빼고_보여준다() throws Exception {
        request(Long.MAX_VALUE, Instant.now());

        list(leaderId).andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].requestId").value(contains((int) requestId)));
    }

    @Test
    void 페이지로_나눠서_본다() throws Exception {
        long second = request(UserRows.insert(jdbc, "둘째"), Instant.now());

        as(leaderId, get("/v1/clubs/{clubId}/join-requests", clubId).param("page", "1").param("size", "1"))
                .andExpect(jsonPath("$.content[*].requestId").value(contains((int) second)))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.hasNext").value(false));
    }

    @ParameterizedTest
    @CsvSource({"-1,20", "0,0", "0,51"})
    void 페이지_번호나_크기가_틀리면_400_INVALID_REQUEST(String page, String size) throws Exception {
        expectError(as(leaderId, get("/v1/clubs/{clubId}/join-requests", clubId).param("page", page).param("size", size)),
                400, "INVALID_REQUEST");
    }

    // ---------- 승인 ----------

    @Test
    void 승인하면_멤버가_되고_club_joined를_보낸다() throws Exception {
        approve(staffId, requestId).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$.requestId").value(requestId))
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.memberCount").value(4));

        assertThat(isMember(userId)).isTrue();
        assertThat(memberCount()).isEqualTo(4);
        assertThat(statusOf(requestId)).isEqualTo(ClubJoinRequestStatus.APPROVED);
        verify(events).publish(new EventPayload.ClubJoined(clubId, userId));
        list(leaderId).andExpect(jsonPath("$.totalElements").value(0));
        as(userId, get("/v1/clubs/{clubId}", clubId)).andExpect(jsonPath("$.myRole").value("MEMBER"))
                .andExpect(jsonPath("$.myJoinRequest").value(nullValue()));
    }

    @Test
    void 승인하는_사람과_차단_관계여도_신청하고_승인받을_수_있다() throws Exception {
        long blocked = UserRows.insert(jdbc, "차단관계");
        jdbc.update("insert into blocks (blocked_at, blocked_id, blocker_id) values (now(), ?, ?)", blocked, leaderId);
        as(blocked, post("/v1/clubs/{clubId}/members", clubId)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.result").value("REQUESTED"));
        long blockedRequest = joinRequests.findByClubIdAndPendingUserId(clubId, blocked).orElseThrow().getId();

        approve(leaderId, blockedRequest).andExpect(status().isOk());

        assertThat(isMember(blocked)).isTrue();
    }

    @Test
    void 정원이_찼으면_승인은_409_CLUB_FULL이고_신청은_대기로_남는다() throws Exception {
        jdbc.update("update clubs set capacity = 3 where id = ?", clubId);
        em.clear();

        expectError(approve(leaderId, requestId), 409, "CLUB_FULL");

        assertThat(statusOf(requestId)).isEqualTo(ClubJoinRequestStatus.PENDING);
        assertThat(memberCount()).isEqualTo(3);
        verify(events, never()).publish(any());
        // 자리가 나면 같은 신청을 승인할 수 있다
        as(memberId, delete("/v1/clubs/{clubId}/members/me", clubId)).andExpect(status().isNoContent());
        approve(leaderId, requestId).andExpect(status().isOk()).andExpect(jsonPath("$.memberCount").value(3));
    }

    @Test
    void 바로_가입으로_바뀐_클럽에서도_남은_신청을_승인하거나_거절할_수_있다() throws Exception {
        long second = request(UserRows.insert(jdbc, "둘째"), Instant.now());
        jdbc.update("update clubs set join_type = 'INSTANT' where id = ?", clubId);
        em.clear();

        reject(leaderId, second).andExpect(status().isOk());
        approve(leaderId, requestId).andExpect(status().isOk());

        assertThat(isMember(userId)).isTrue();
    }

    // ---------- 거절 ----------

    @Test
    void 거절하면_멤버가_되지_않고_이벤트도_없다() throws Exception {
        reject(leaderId, requestId).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$.requestId").value(requestId))
                .andExpect(jsonPath("$.status").value("REJECTED"));

        assertThat(statusOf(requestId)).isEqualTo(ClubJoinRequestStatus.REJECTED);
        assertThat(isMember(userId)).isFalse();
        assertThat(memberCount()).isEqualTo(3);
        verify(events, never()).publish(any());
    }

    // ---------- 승인·거절 공통 에러 ----------

    @ParameterizedTest
    @EnumSource(value = ClubJoinRequestStatus.class, names = "PENDING", mode = EnumSource.Mode.EXCLUDE)
    void 이미_처리된_신청이면_409_CLUB_JOIN_REQUEST_NOT_PENDING(ClubJoinRequestStatus status) throws Exception {
        long done = finished(status);

        expectError(approve(leaderId, done), 409, "CLUB_JOIN_REQUEST_NOT_PENDING");
        expectError(reject(leaderId, done), 409, "CLUB_JOIN_REQUEST_NOT_PENDING");

        assertThat(statusOf(done)).isEqualTo(status);
        assertThat(memberCount()).isEqualTo(3);
    }

    @Test
    void 만료_작업이_아직_못_본_지난_신청도_처리할_수_없다() throws Exception {
        long overdue = expiredRequest(UserRows.insert(jdbc, "지난신청"));

        expectError(approve(leaderId, overdue), 409, "CLUB_JOIN_REQUEST_NOT_PENDING");
        expectError(reject(leaderId, overdue), 409, "CLUB_JOIN_REQUEST_NOT_PENDING");

        assertThat(memberCount()).isEqualTo(3);
    }

    @Test
    void 없는_신청이나_다른_클럽의_신청이면_404_CLUB_JOIN_REQUEST_NOT_FOUND() throws Exception {
        long other = requestOfOtherClub();

        for (long request : List.of(other, Long.MAX_VALUE)) {
            expectError(approve(leaderId, request), 404, "CLUB_JOIN_REQUEST_NOT_FOUND");
            expectError(reject(leaderId, request), 404, "CLUB_JOIN_REQUEST_NOT_FOUND");
        }
        assertThat(statusOf(other)).isEqualTo(ClubJoinRequestStatus.PENDING);
    }

    @Test
    void 일반_멤버와_신청한_본인과_다른_클럽의_클럽장은_403_NOT_CLUB_STAFF() throws Exception {
        long otherLeader = UserRows.insert(jdbc, "다른클럽장");
        ClubRows.insert(jdbc, "Other Club", otherLeader, 30, ClubJoinType.APPROVAL);

        for (long user : List.of(memberId, userId, otherLeader)) {
            expectError(list(user), 403, "NOT_CLUB_STAFF");
            expectError(approve(user, requestId), 403, "NOT_CLUB_STAFF");
            expectError(reject(user, requestId), 403, "NOT_CLUB_STAFF");
        }
        assertThat(statusOf(requestId)).isEqualTo(ClubJoinRequestStatus.PENDING);
    }

    // ---------- 취소 ----------

    @Test
    void 내_신청만_취소되고_이벤트는_없다() throws Exception {
        long second = request(UserRows.insert(jdbc, "둘째"), Instant.now());

        cancel(userId).andExpect(status().isNoContent());

        assertThat(statusOf(requestId)).isEqualTo(ClubJoinRequestStatus.CANCELLED);
        assertThat(statusOf(second)).isEqualTo(ClubJoinRequestStatus.PENDING);
        verify(events, never()).publish(any());
        expectError(approve(leaderId, requestId), 409, "CLUB_JOIN_REQUEST_NOT_PENDING");
    }

    @Test
    void 취소할_신청이_없거나_이미_처리됐거나_기한이_지났으면_404_CLUB_JOIN_REQUEST_NOT_FOUND() throws Exception {
        expectError(cancel(memberId), 404, "CLUB_JOIN_REQUEST_NOT_FOUND");
        long late = UserRows.insert(jdbc, "지난신청");
        expiredRequest(late);
        expectError(cancel(late), 404, "CLUB_JOIN_REQUEST_NOT_FOUND");

        approve(leaderId, requestId).andExpect(status().isOk());
        expectError(cancel(userId), 404, "CLUB_JOIN_REQUEST_NOT_FOUND");
        assertThat(isMember(userId)).isTrue();
    }

    // ---------- 공통 ----------

    @Test
    void 없는_클럽이면_404_CLUB_NOT_FOUND() throws Exception {
        clubId = Long.MAX_VALUE;

        expectError(list(leaderId), 404, "CLUB_NOT_FOUND");
        expectError(approve(leaderId, requestId), 404, "CLUB_NOT_FOUND");
        expectError(reject(leaderId, requestId), 404, "CLUB_NOT_FOUND");
        expectError(cancel(userId), 404, "CLUB_NOT_FOUND");
    }

    @Test
    void 로그인하지_않으면_401() throws Exception {
        mvc.perform(get("/v1/clubs/{clubId}/join-requests", clubId)).andExpect(status().isUnauthorized());
        mvc.perform(post("/v1/clubs/{clubId}/join-requests/{requestId}/approve", clubId, requestId))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/v1/clubs/{clubId}/join-requests/{requestId}/reject", clubId, requestId))
                .andExpect(status().isUnauthorized());
        mvc.perform(delete("/v1/clubs/{clubId}/join-requests/me", clubId)).andExpect(status().isUnauthorized());
    }
}
