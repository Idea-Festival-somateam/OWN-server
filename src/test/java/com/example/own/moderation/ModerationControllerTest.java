package com.example.own.moderation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.club.domain.ClubJoinType;
import com.example.own.club.domain.ClubRole;
import com.example.own.event.EventPayload;
import com.example.own.event.EventPublisher;
import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.internal.security.InternalTokenFilter;
import com.example.own.moderation.domain.ModerationCategory;
import com.example.own.moderation.service.StrikeRecorder;
import com.example.own.notification.domain.NotificationType;
import com.example.own.notification.service.NotificationMessage;
import com.example.own.notification.service.NotificationSender;
import com.example.own.post.domain.JoinScope;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostConditions;
import com.example.own.support.ClubRows;
import com.example.own.support.GwangjuRegions;
import com.example.own.support.UserRows;
import com.example.own.user.domain.Sport;
import jakarta.persistence.EntityManager;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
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

/** contracts/api/11-moderation.md와 07의 timeoutUntil. PRD v2 BR-79~BR-85. */
@SpringBootTest
@Transactional
class ModerationControllerTest {

    static final String SECRET = "걸린 댓글 원문";

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    JwtTokenProvider tokenProvider;

    @Autowired
    StrikeRecorder recorder;

    @Autowired
    EntityManager em;

    @MockitoBean
    EventPublisher events;

    @MockitoBean
    NotificationSender notifications;

    MockMvc mvc;
    long user;
    long leader;
    long staff;
    long otherLeader;
    long clubId;
    long otherClubId;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        user = UserRows.insert(jdbc, "스매시");
        leader = UserRows.insert(jdbc, "클럽장");
        staff = UserRows.insert(jdbc, "운영진");
        otherLeader = UserRows.insert(jdbc, "다른클럽장");
        clubId = ClubRows.insert(jdbc, "우리클럽", leader, 20, ClubJoinType.INSTANT);
        otherClubId = ClubRows.insert(jdbc, "다른클럽", otherLeader, 20, ClubJoinType.INSTANT);
        ClubRows.addMember(jdbc, clubId, user, ClubRole.MEMBER);
        ClubRows.addMember(jdbc, clubId, staff, ClubRole.STAFF);
        ClubRows.addMember(jdbc, otherClubId, user, ClubRole.MEMBER);
    }

    // --- 알림 (BR-108) ---

    @Test
    void 경고와_타임아웃_알림에는_항목과_끝나는_시간만_있고_원문은_없다() {
        flag();
        flag();

        assertThat(sent()).extracting(NotificationMessage::userId, NotificationMessage::type)
                .containsExactly(tuple(user, NotificationType.MODERATION_WARNED),
                        tuple(user, NotificationType.USER_TIMED_OUT));
        assertThat(sent()).allSatisfy(message -> {
            assertThat(message.title() + message.body()).doesNotContain(SECRET);
            assertThat(message.body()).contains("참가자 댓글이").contains("항목: 욕설·모욕, 비하.");
            assertThat(message.postId()).isNull();
            assertThat(message.clubId()).isNull();
        });
        String until = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.of("Asia/Seoul"))
                .format(last("timeout_until"));
        assertThat(sent().getLast().body()).contains(until + "까지 댓글과 채팅을 쓸 수 없어요");
    }

    @Test
    void 해제_요청은_그_클럽의_클럽장만_받고_글과_원문은_없다() throws Exception {
        timeout();
        Mockito.clearInvocations(notifications);

        request(clubId, user).andExpect(status().isCreated());
        request(clubId, user).andExpect(status().isConflict());

        assertThat(sent()).singleElement().satisfies(message -> {
            assertThat(message.userId()).isEqualTo(leader);
            assertThat(message.type()).isEqualTo(NotificationType.TIMEOUT_RELEASE_REQUESTED);
            assertThat(message.clubId()).isEqualTo(clubId);
            assertThat(message.body()).isEqualTo("스매시님이 우리클럽에서 타임아웃을 풀어 달라고 요청했어요.");
        });
    }

    @ParameterizedTest
    @CsvSource({"release, 타임아웃이 풀렸어요", "keep, 타임아웃이 그대로예요"})
    void 클럽장이_고르면_요청한_사람이_결과를_받는다(String decision, String title) throws Exception {
        timeout();
        request(clubId, user);
        long requestId = requestId(clubId);
        Mockito.clearInvocations(notifications);

        decide(clubId, requestId, leader, decision).andExpect(status().is2xxSuccessful());
        decide(clubId, requestId, leader, decision).andExpect(status().is4xxClientError());

        assertThat(sent()).singleElement().satisfies(message -> {
            assertThat(message.userId()).isEqualTo(user);
            assertThat(message.type()).isEqualTo(NotificationType.TIMEOUT_RELEASE_DECIDED);
            assertThat(message.clubId()).isEqualTo(clubId);
            assertThat(message.title()).isEqualTo(title);
        });
    }

    // --- 횟수와 타임아웃 ---

    @Test
    void 걸린_적이_없으면_모두_비어_있다() throws Exception {
        mine(user).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$.strikeCount").value(0))
                .andExpect(jsonPath("$.strikeResetAt").value(nullValue()))
                .andExpect(jsonPath("$.timeout").value(nullValue()))
                .andExpect(jsonPath("$.lastFlagged").value(hasSize(0)));
        mvc.perform(get("/v1/me/moderation")).andExpect(status().isUnauthorized());
    }

    @Test
    void 처음은_경고라서_막지_않고_원문과_항목을_본인에게_보여_준다() throws Exception {
        flag();

        mine(user).andExpect(jsonPath("$.strikeCount").value(1))
                .andExpect(jsonPath("$.strikeResetAt").value(endsWith("+09:00")))
                .andExpect(jsonPath("$.timeout").value(nullValue()))
                .andExpect(jsonPath("$.lastFlagged[0].source").value("COMMENT"))
                .andExpect(jsonPath("$.lastFlagged[0].content").value(SECRET))
                .andExpect(jsonPath("$.lastFlagged[0].categories").value(contains("INSULT", "HATE")));
        clubRoom(clubId).andExpect(jsonPath("$.timeoutUntil").value(nullValue()));
        verify(events, times(0)).publish(new EventPayload.UserTimeoutChanged(user));
    }

    @ParameterizedTest
    @CsvSource({"2, 24", "3, 168", "4, 720", "5, 720"})
    void 횟수마다_정해진_시간만큼_막는다(int strikes, int hours) throws Exception {
        for (int i = 0; i < strikes; i++) {
            flag();
        }

        mine(user).andExpect(jsonPath("$.strikeCount").value(strikes))
                .andExpect(jsonPath("$.lastFlagged").value(hasSize(1)));
        Duration timeout = Duration.between(last("flagged_at"), last("timeout_until"));
        assertThat(timeout).isEqualTo(Duration.ofHours(hours));
        verify(events, times(strikes - 1)).publish(new EventPayload.UserTimeoutChanged(user));
    }

    @Test
    void 경고만_받았으면_받은_때부터_30일_뒤에_0이_된다() throws Exception {
        flag();
        age(Duration.ofDays(30).minusMinutes(1));
        mine(user).andExpect(jsonPath("$.strikeCount").value(1));

        age(Duration.ofMinutes(2));

        mine(user).andExpect(jsonPath("$.strikeCount").value(0))
                .andExpect(jsonPath("$.strikeResetAt").value(nullValue()))
                .andExpect(jsonPath("$.lastFlagged").value(hasSize(0)));
        flag();
        mine(user).andExpect(jsonPath("$.strikeCount").value(1)).andExpect(jsonPath("$.timeout").value(nullValue()));
    }

    @Test
    void 타임아웃을_받았으면_끝난_때부터_30일을_센다() throws Exception {
        timeout();
        age(Duration.ofDays(31).minusMinutes(1));
        mine(user).andExpect(jsonPath("$.strikeCount").value(2)).andExpect(jsonPath("$.timeout").value(nullValue()));

        age(Duration.ofMinutes(2));

        mine(user).andExpect(jsonPath("$.strikeCount").value(0));
    }

    // --- 해제 요청 ---

    @Test
    void 해제_요청은_타임아웃마다_클럽마다_한_번이다() throws Exception {
        rejected(request(clubId, user), 409, "NOT_TIMED_OUT");
        timeout();

        request(clubId, user).andExpect(status().isCreated())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$.clubId").value(clubId))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.createdAt").value(endsWith("+09:00")));
        rejected(request(clubId, user), 409, "RELEASE_REQUEST_ALREADY_SENT");
        decide(clubId, requestId(clubId), leader, "keep").andExpect(jsonPath("$.status").value("KEPT"));
        rejected(request(clubId, user), 409, "RELEASE_REQUEST_ALREADY_SENT");
        request(otherClubId, user).andExpect(status().isCreated());
        mine(user).andExpect(jsonPath("$.timeout.releaseRequests[*].status").value(contains("KEPT", "PENDING")))
                .andExpect(jsonPath("$.timeout.releasedClubIds").value(hasSize(0)));

        flag();

        request(clubId, user).andExpect(status().isCreated());
    }

    @Test
    void 멤버가_아니거나_클럽장이거나_클럽이_없으면_요청할_수_없다() throws Exception {
        rejected(request(clubId, otherLeader), 403, "NOT_CLUB_MEMBER");
        rejected(request(clubId, leader), 400, "CANNOT_TARGET_LEADER");
        rejected(request(Long.MAX_VALUE, user), 404, "CLUB_NOT_FOUND");
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"message\": \"   \"}"})
    void 요청_글이_비었으면_거절한다(String body) throws Exception {
        timeout();
        rejected(send(clubId, user, body), 400, "INVALID_REQUEST");
        rejected(send(clubId, user, "{\"message\": \"" + "가".repeat(201) + "\"}"), 400, "INVALID_REQUEST");
        send(clubId, user, "{\"message\": \"  " + "가".repeat(200) + "  \"}").andExpect(status().isCreated());
    }

    // --- 원문을 볼 수 있는 사람 (BR-85) ---

    @Test
    void 원문은_요청을_받은_클럽의_클럽장만_본다() throws Exception {
        timeout();
        request(clubId, user);
        long requestId = requestId(clubId);

        detail(clubId, requestId, leader).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(7))
                .andExpect(jsonPath("$.user.nickname").value("스매시"))
                .andExpect(jsonPath("$.message").value("잘못했어요"))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.flagged[0].length()").value(4))
                .andExpect(jsonPath("$.flagged[0].content").value(SECRET));

        hidden(detail(clubId, requestId, staff), 403, "NOT_CLUB_LEADER");
        hidden(detail(clubId, requestId, user), 403, "NOT_CLUB_LEADER");
        hidden(detail(clubId, requestId, otherLeader), 403, "NOT_CLUB_LEADER");
        // 요청받지 않은 클럽의 클럽장이 자기 클럽 주소로 찾아도 없다
        hidden(detail(otherClubId, requestId, otherLeader), 404, "RELEASE_REQUEST_NOT_FOUND");
        hidden(list(clubId, leader), 200, null);
    }

    @Test
    void 클럽장이_바뀌면_새_클럽장이_본다() throws Exception {
        timeout();
        request(clubId, user);
        role(leader, "MEMBER");
        role(staff, "LEADER");

        rejected(list(clubId, leader), 403, "NOT_CLUB_LEADER");
        hidden(detail(clubId, requestId(clubId), leader), 403, "NOT_CLUB_LEADER");
        detail(clubId, requestId(clubId), staff).andExpect(jsonPath("$.flagged[0].content").value(SECRET));
    }

    @Test
    void 걸린_지_30일이_지나면_클럽장에게도_원문을_주지_않는다() throws Exception {
        for (int i = 0; i < 4; i++) {
            flag();
        }
        request(clubId, user);
        age(Duration.ofDays(30).plusMinutes(1));

        detail(clubId, requestId(clubId), leader).andExpect(jsonPath("$.flagged").value(hasSize(0)))
                .andExpect(jsonPath("$.status").value("EXPIRED"));
        mine(user).andExpect(jsonPath("$.lastFlagged").value(hasSize(0)));
    }

    // --- 풀기 ---

    @Test
    void 풀면_그_클럽_방과_그_클럽_모집글_방만_풀리고_횟수는_그대로다() throws Exception {
        timeout();
        long clubPost = writePost(clubId);
        long otherPost = writePost(otherClubId);
        long personalPost = writePost(null);
        jdbc.update("insert into club_alliances (club_a_id, club_b_id, allied_at) values (?, ?, '2026-12-20 00:00:00')",
                clubId, otherClubId);
        long allianceId = jdbc.queryForObject("select max(id) from club_alliances", Long.class);
        jdbc.update("update club_members set role = 'STAFF' where club_id = ? and user_id = ?", clubId, user);
        for (ResultActions room : List.of(clubRoom(clubId), clubRoom(otherClubId), postRoom(clubPost),
                postRoom(otherPost), postRoom(personalPost), allianceRoom(allianceId), direct())) {
            room.andExpect(status().isOk()).andExpect(jsonPath("$.timeoutUntil").value(endsWith("+09:00")));
        }

        request(clubId, user);
        decide(clubId, requestId(clubId), leader, "release").andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$.status").value("RELEASED"));

        for (ResultActions room : List.of(clubRoom(clubId), postRoom(clubPost))) {
            room.andExpect(jsonPath("$.timeoutUntil").value(nullValue()));
        }
        for (ResultActions room : List.of(clubRoom(otherClubId), postRoom(otherPost), postRoom(personalPost),
                allianceRoom(allianceId), direct())) {
            room.andExpect(jsonPath("$.timeoutUntil").value(endsWith("+09:00")));
        }
        mine(user).andExpect(jsonPath("$.strikeCount").value(2))
                .andExpect(jsonPath("$.timeout.releasedClubIds").value(contains((int) clubId)));
        verify(events, times(2)).publish(new EventPayload.UserTimeoutChanged(user));

        flag();

        clubRoom(clubId).andExpect(jsonPath("$.timeoutUntil").value(endsWith("+09:00")));
    }

    @Test
    void 타임아웃이_아니거나_멤버가_아니면_timeoutUntil은_null이다() throws Exception {
        clubRoom(clubId).andExpect(jsonPath("$.timeoutUntil").value(nullValue()));
        direct().andExpect(jsonPath("$.timeoutUntil").value(nullValue()));
        timeout();
        jdbc.update("delete from club_members where club_id = ? and user_id = ?", clubId, user);
        em.clear();

        clubRoom(clubId).andExpect(jsonPath("$.member").value(false))
                .andExpect(jsonPath("$.timeoutUntil").value(nullValue()));
    }

    @Test
    void 이미_처리했거나_없는_요청은_처리할_수_없다() throws Exception {
        timeout();
        request(clubId, user);
        long requestId = requestId(clubId);
        rejected(decide(clubId, requestId, staff, "release"), 403, "NOT_CLUB_LEADER");
        rejected(decide(clubId, requestId, user, "release"), 403, "NOT_CLUB_LEADER");
        rejected(decide(otherClubId, requestId, otherLeader, "release"), 404, "RELEASE_REQUEST_NOT_FOUND");
        decide(clubId, requestId, leader, "keep").andExpect(status().isOk());

        rejected(decide(clubId, requestId, leader, "release"), 409, "RELEASE_REQUEST_NOT_PENDING");
        clubRoom(clubId).andExpect(jsonPath("$.timeoutUntil").value(endsWith("+09:00")));
        verify(events, times(1)).publish(new EventPayload.UserTimeoutChanged(user));
    }

    @Test
    void 요청한_뒤에_클럽장이_된_사람은_스스로_풀_수_없다() throws Exception {
        timeout();
        request(clubId, user);
        role(leader, "MEMBER");
        role(user, "LEADER");

        rejected(decide(clubId, requestId(clubId), user, "release"), 400, "CANNOT_TARGET_LEADER");
        rejected(decide(clubId, requestId(clubId), user, "keep"), 400, "CANNOT_TARGET_LEADER");
    }

    // --- 만료 ---

    @Test
    void 타임아웃이_끝난_요청은_목록에서_빠지고_처리할_수_없다() throws Exception {
        timeout();
        request(clubId, user);
        list(clubId, leader).andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].length()").value(5))
                .andExpect(jsonPath("$.content[0].user.userId").value(user));

        age(Duration.ofHours(24).plusMinutes(1));

        list(clubId, leader).andExpect(jsonPath("$.totalElements").value(0));
        rejected(decide(clubId, requestId(clubId), leader, "release"), 409, "RELEASE_REQUEST_NOT_PENDING");
    }

    @Test
    void 클럽을_나가면_만료되고_다시_들어와도_돌아오지_않는다() throws Exception {
        timeout();
        request(clubId, user);
        request(otherClubId, user);
        mvc.perform(as(delete("/v1/clubs/" + clubId + "/members/me"), user)).andExpect(status().isNoContent());
        em.flush();
        ClubRows.addMember(jdbc, clubId, user, ClubRole.MEMBER);
        em.clear();

        list(clubId, leader).andExpect(jsonPath("$.totalElements").value(0));
        mine(user).andExpect(jsonPath("$.timeout.releaseRequests[*].status").value(contains("EXPIRED", "PENDING")));
        rejected(request(clubId, user), 409, "RELEASE_REQUEST_ALREADY_SENT");
    }

    @Test
    void 강퇴되면_만료되고_클럽을_해체하면_지운다() throws Exception {
        timeout();
        request(clubId, user);
        request(otherClubId, user);

        mvc.perform(as(delete("/v1/clubs/" + clubId + "/members/" + user), leader)).andExpect(status().isNoContent());
        mvc.perform(as(delete("/v1/clubs/" + otherClubId), otherLeader)).andExpect(status().isNoContent());
        em.flush();
        em.clear();

        mine(user).andExpect(jsonPath("$.timeout.releaseRequests[*].status").value(contains("EXPIRED")));
    }

    @Test
    void 새_타임아웃을_받으면_앞의_요청은_만료된다() throws Exception {
        timeout();
        request(clubId, user);

        flag();
        em.flush();
        em.clear();

        list(clubId, leader).andExpect(jsonPath("$.totalElements").value(0));
        rejected(decide(clubId, requestId(clubId), leader, "release"), 409, "RELEASE_REQUEST_NOT_PENDING");
    }

    // --- 도우미 ---

    private List<NotificationMessage> sent() {
        return Mockito.mockingDetails(notifications).getInvocations().stream()
                .map(call -> (NotificationMessage) call.getArgument(0)).toList();
    }

    private void flag() {
        recorder.recordComment(user, SECRET, Instant.now(), List.of(ModerationCategory.INSULT, ModerationCategory.HATE));
    }

    /** 2번째로 걸려 24시간 타임아웃 */
    private void timeout() {
        flag();
        flag();
    }

    /** 지금까지의 기록이 그만큼 더 오래된 것으로 바꾼다 */
    private void age(Duration by) {
        em.flush();
        long seconds = by.toSeconds();
        jdbc.update("""
                update moderation_strikes set flagged_at = timestampadd(second, ?, flagged_at),
                       timeout_until = timestampadd(second, ?, timeout_until)
                """, -seconds, -seconds);
        jdbc.update("update flagged_contents set flagged_at = timestampadd(second, ?, flagged_at)", -seconds);
        jdbc.update("update timeout_release_requests set timeout_until = timestampadd(second, ?, timeout_until)",
                -seconds);
        em.clear();
    }

    private Instant last(String column) {
        em.flush();
        return jdbc.queryForObject("select " + column + " from moderation_strikes order by id desc limit 1",
                Timestamp.class).toInstant();
    }

    private void role(long userId, String role) {
        em.flush();
        jdbc.update("update club_members set role = ? where club_id = ? and user_id = ?", role, clubId, userId);
        em.clear();
    }

    private long requestId(long club) {
        em.flush();
        return jdbc.queryForObject("select max(id) from timeout_release_requests where club_id = ?", Long.class, club);
    }

    /** user가 작성자인 모집 중인 글 */
    private long writePost(Long club) {
        Instant start = Instant.now().plus(Duration.ofDays(3));
        Post post = Post.create(user, "모임",
                Sport.BADMINTON, null, GwangjuRegions.BUK_GU,
                "체육관", start, start.plus(Duration.ofHours(2)), null, 6,
                PostConditions.NONE, List.of(), "같이 해요", Instant.now());
        em.persist(club == null ? post : post.forClub(club, JoinScope.ANYONE));
        em.flush();
        return post.getId();
    }

    private ResultActions mine(long userId) throws Exception {
        return mvc.perform(as(get("/v1/me/moderation"), userId));
    }

    private ResultActions request(long club, long userId) throws Exception {
        return send(club, userId, "{\"message\": \" 잘못했어요 \"}");
    }

    private ResultActions send(long club, long userId, String json) throws Exception {
        return mvc.perform(as(post("/v1/clubs/" + club + "/timeout-release-requests"), userId)
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions list(long club, long userId) throws Exception {
        return mvc.perform(as(get("/v1/clubs/" + club + "/timeout-release-requests"), userId));
    }

    private ResultActions detail(long club, long requestId, long userId) throws Exception {
        return mvc.perform(as(get("/v1/clubs/" + club + "/timeout-release-requests/" + requestId), userId));
    }

    private ResultActions decide(long club, long requestId, long userId, String decision) throws Exception {
        return mvc.perform(as(post("/v1/clubs/" + club + "/timeout-release-requests/" + requestId + "/" + decision),
                userId));
    }

    private ResultActions clubRoom(long club) throws Exception {
        return internal("/internal/v1/clubs/" + club + "/chat-membership?userId=" + user);
    }

    private ResultActions postRoom(long postId) throws Exception {
        return internal("/internal/v1/posts/" + postId + "/chat-membership?userId=" + user);
    }

    private ResultActions allianceRoom(long allianceId) throws Exception {
        return internal("/internal/v1/alliances/" + allianceId + "/chat-membership?userId=" + user);
    }

    private ResultActions direct() throws Exception {
        return internal("/internal/v1/direct-chat/permission?userId=" + user + "&targetUserId=" + leader);
    }

    private ResultActions internal(String url) throws Exception {
        return mvc.perform(get(url).header(InternalTokenFilter.HEADER, "test-internal-token"));
    }

    private MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, long userId) {
        return request.header("Authorization", "Bearer " + tokenProvider.issueAccess(userId).value());
    }

    private static void hidden(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status));
        if (code != null) {
            result.andExpect(jsonPath("$.code").value(code));
        }
        assertThat(result.andReturn().getResponse().getContentAsString()).doesNotContain(SECRET);
    }

    private static void rejected(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }
}
