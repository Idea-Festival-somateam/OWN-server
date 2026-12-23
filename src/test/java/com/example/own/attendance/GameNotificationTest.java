package com.example.own.attendance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.attendance.service.AttendanceCloseService;
import com.example.own.attendance.service.AttendanceRequestService;
import com.example.own.club.domain.ClubJoinType;
import com.example.own.club.domain.ClubRole;
import com.example.own.event.EventPublisher;
import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.grade.service.OwnLevelService;
import com.example.own.notification.domain.NotificationType;
import com.example.own.notification.service.NotificationMessage;
import com.example.own.notification.service.NotificationSender;
import com.example.own.participation.domain.Participation;
import com.example.own.participation.repository.ParticipationRepository;
import com.example.own.post.domain.JoinScope;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostConditions;
import com.example.own.post.repository.PostRepository;
import com.example.own.review.service.MvpNotifyService;
import com.example.own.support.ClubRows;
import com.example.own.support.GwangjuRegions;
import com.example.own.support.UserRows;
import com.example.own.user.domain.Sport;
import jakarta.persistence.EntityManager;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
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

/** 출석, 평가, MVP, OWN 등급 알림마다 받는 사람과 한 번만 가는지 (PRD v2 BR-108, contracts/api/10-game-record.md). */
@SpringBootTest
@Transactional
class GameNotificationTest {

    static final Duration HOUR = Duration.ofHours(1);

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    EntityManager em;

    @Autowired
    JwtTokenProvider tokenProvider;

    @Autowired
    PostRepository posts;

    @Autowired
    ParticipationRepository participations;

    @Autowired
    AttendanceRequestService requestService;

    @Autowired
    AttendanceCloseService closeService;

    @Autowired
    MvpNotifyService mvpService;

    @Autowired
    OwnLevelService levelService;

    @MockitoBean
    EventPublisher events;

    @MockitoBean
    NotificationSender notifications;

    /** 모임이 끝난 시각. 실제 시각에서 1시간 전이라 API로도 기록할 수 있다 */
    final Instant endAt = Instant.now().truncatedTo(ChronoUnit.SECONDS).minus(HOUR);

    MockMvc mvc;
    long leader;
    long staff;
    long member;
    long outsider;
    long club;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        leader = UserRows.insert(jdbc, "클럽장");
        staff = UserRows.insert(jdbc, "운영진");
        member = UserRows.insert(jdbc, "멤버");
        outsider = UserRows.insert(jdbc, "외부인");
        club = ClubRows.insert(jdbc, "북구셔틀콕", leader, 20, ClubJoinType.INSTANT);
        ClubRows.addMember(jdbc, club, staff, ClubRole.STAFF);
        ClubRows.addMember(jdbc, club, member, ClubRole.MEMBER);
    }

    // --- 출석 기록 요청 ---

    @Test
    void 모임이_끝나면_참가한_클럽장에게_한_번_기한_12시간_전에_한_번_더_알린다() {
        long postId = game(leader, member);

        requestAt(endAt.minusSeconds(1));
        assertThat(sent(postId)).isEmpty();

        requestAt(endAt);
        requestAt(endAt.plus(HOUR));
        assertThat(sent(postId)).extracting(NotificationMessage::userId, NotificationMessage::type)
                .containsExactly(tuple(leader, NotificationType.ATTENDANCE_REQUESTED));
        assertThat(sent(postId).getFirst().clubId()).isEqualTo(club);

        requestAt(endAt.plus(Duration.ofHours(36)).minusSeconds(1));
        assertThat(sent(postId)).hasSize(1);
        requestAt(endAt.plus(Duration.ofHours(36)));
        requestAt(endAt.plus(Duration.ofHours(37)));
        assertThat(sent(postId)).hasSize(2);
        assertThat(sent(postId).getLast().body()).contains("아직 기록하지 않았어요");
    }

    @Test
    void 클럽장이_참가하지_않았으면_대리인이_받고_대리인도_없으면_클럽장이_받는다() throws Exception {
        long withDeputy = game(staff, member);
        assign(withDeputy, member).andExpect(status().isOk());
        long without = game(staff, member);
        Mockito.clearInvocations(notifications);

        requestAt(endAt);

        assertThat(sent(withDeputy)).singleElement().satisfies(message -> {
            assertThat(message.userId()).isEqualTo(member);
            assertThat(message.body()).doesNotContain("대리인");
        });
        assertThat(sent(without)).singleElement().satisfies(message -> {
            assertThat(message.userId()).isEqualTo(leader);
            assertThat(message.body()).contains("대리인을 정해");
        });
    }

    @Test
    void 첫_알림을_놓쳤으면_하나만_보내고_기한이_지났으면_보내지_않는다() {
        long late = game(leader, member);
        requestAt(endAt.plus(Duration.ofHours(40)));
        requestAt(endAt.plus(Duration.ofHours(41)));
        assertThat(sent(late)).hasSize(1);

        long over = game(leader, member);
        requestAt(endAt.plus(Duration.ofHours(48)));
        assertThat(sent(over)).isEmpty();
    }

    @Test
    void 이미_기록했거나_개인_모집글이거나_취소된_글이면_요청하지_않는다() throws Exception {
        long recorded = game(leader, member);
        record(recorded, "PRESENT", "PRESENT").andExpect(status().isOk());
        long personal = save(leader, null, member);
        long cancelled = game(leader, member);
        jdbc.update("update posts set status = 'CANCELLED' where id = ?", cancelled);
        em.clear();
        Mockito.clearInvocations(notifications);

        requestAt(endAt.plus(Duration.ofHours(40)));

        for (long postId : new long[] {recorded, personal, cancelled}) {
            assertThat(sent(postId)).isEmpty();
        }
    }

    // --- 출석 기록 ---

    @Test
    void 처음_저장하면_출석한_사람에게_평가가_노쇼에게_노쇼가_간다() throws Exception {
        long postId = game(leader, member, outsider);

        record(postId, "PRESENT", "LATE", "NO_SHOW").andExpect(status().isOk());

        assertThat(sent(postId)).extracting(NotificationMessage::userId, NotificationMessage::type)
                .containsExactlyInAnyOrder(tuple(leader, NotificationType.REVIEW_OPENED),
                        tuple(member, NotificationType.REVIEW_OPENED),
                        tuple(outsider, NotificationType.ATTENDANCE_NO_SHOW));
    }

    @Test
    void 고치면_새로_노쇼가_된_사람만_받는다() throws Exception {
        long postId = game(leader, member, outsider);
        record(postId, "PRESENT", "PRESENT", "NO_SHOW");
        em.flush();
        em.clear();
        Mockito.clearInvocations(notifications);

        record(postId, "PRESENT", "NO_SHOW", "NO_SHOW").andExpect(status().isOk());

        assertThat(sent(postId)).extracting(NotificationMessage::userId, NotificationMessage::type)
                .containsExactly(tuple(member, NotificationType.ATTENDANCE_NO_SHOW));
    }

    @Test
    void 전원_출석으로_처리돼도_모두에게_평가를_알린다() {
        long postId = game(leader, member);
        em.flush();

        closeService.process(endAt.plus(Duration.ofHours(48)));

        assertThat(sent(postId)).extracting(NotificationMessage::userId, NotificationMessage::type)
                .containsExactlyInAnyOrder(tuple(leader, NotificationType.REVIEW_OPENED),
                        tuple(member, NotificationType.REVIEW_OPENED));
    }

    // --- 대리인 ---

    @Test
    void 대리인을_정하고_바꾸고_해제하면_그_사람만_받는다() throws Exception {
        long postId = game(staff, member);

        assign(postId, member).andExpect(status().isOk());
        assign(postId, member).andExpect(status().isOk());
        assertThat(roleChanges(postId)).containsExactly(tuple(member, "출석 기록 대리인이 됐어요"));

        Mockito.clearInvocations(notifications);
        assign(postId, staff).andExpect(status().isOk());
        assertThat(roleChanges(postId)).containsExactly(tuple(member, "출석 기록 대리인에서 해제됐어요"),
                tuple(staff, "출석 기록 대리인이 됐어요"));

        Mockito.clearInvocations(notifications);
        for (int i = 0; i < 2; i++) {
            as(leader, delete("/v1/posts/{id}/attendance/deputy", postId)).andExpect(status().isOk());
        }
        assertThat(roleChanges(postId)).containsExactly(tuple(staff, "출석 기록 대리인에서 해제됐어요"));
    }

    @Test
    void 클럽장이_참가해서_대리인이_없어지면_그_사람에게_알린다() throws Exception {
        long postId = game(staff, member);
        // 아직 시작하지 않은 모임으로 바꾼다
        Instant start = Instant.now().plus(Duration.ofDays(1));
        jdbc.update("update posts set start_at = ?, deadline_at = ?, end_at = ? where id = ?",
                utc(start), utc(start), utc(start.plus(HOUR)), postId);
        em.clear();
        assign(postId, member).andExpect(status().isOk());
        Mockito.clearInvocations(notifications);

        as(leader, post("/v1/posts/{id}/participations", postId)).andExpect(status().isCreated());

        assertThat(roleChanges(postId)).containsExactly(tuple(member, "출석 기록 대리인에서 해제됐어요"));
        em.flush();
        assertThat(jdbc.queryForObject("select deputy_user_id from attendance_sheets where post_id = ?", Long.class,
                postId)).isNull();
    }

    // --- MVP와 등급 ---

    @Test
    void 평가가_끝나면_공동_MVP_모두에게_한_번만_알린다() throws Exception {
        long postId = game(leader, member, outsider);
        record(postId, "PRESENT", "PRESENT", "PRESENT").andExpect(status().isOk());
        long noVotes = game(leader, member);
        record(noVotes, "PRESENT", "PRESENT").andExpect(status().isOk());
        em.flush();
        vote(postId, leader, member);
        vote(postId, member, outsider);
        Mockito.clearInvocations(notifications);
        Instant closed = Instant.now().plus(Duration.ofHours(48));

        mvpService.process(closed.minus(HOUR));
        assertThat(sent(postId)).isEmpty();

        mvpService.process(closed);
        em.flush();
        mvpService.process(closed.plus(HOUR));
        assertThat(sent(postId)).extracting(NotificationMessage::userId, NotificationMessage::type)
                .containsExactlyInAnyOrder(tuple(member, NotificationType.MVP_SELECTED),
                        tuple(outsider, NotificationType.MVP_SELECTED));
        assertThat(sent(noVotes)).isEmpty();
    }

    @Test
    void OWN_등급이_바뀐_사람에게만_한_번_알린다() throws Exception {
        long postId = game(leader, member, outsider);
        record(postId, "PRESENT", "PRESENT", "PRESENT").andExpect(status().isOk());
        em.flush();
        // 두 사람 모두 '높음'을 받지만 멤버만 다섯 번째 경기라 등급이 오른다
        ownLevel(member, "HHSS");
        ownLevel(outsider, "HH");
        for (long target : new long[] {member, outsider}) {
            jdbc.update("insert into game_reviews (post_id, reviewer_id, target_id, level_comparison)"
                    + " values (?, ?, ?, 'HIGHER')", postId, leader, target);
        }
        Mockito.clearInvocations(notifications);
        Instant closed = Instant.now().plus(Duration.ofHours(48));

        levelService.process(closed);
        em.flush();
        levelService.process(closed.plus(HOUR));

        assertThat(all()).singleElement().satisfies(message -> {
            assertThat(message.type()).isEqualTo(NotificationType.OWN_LEVEL_CHANGED);
            assertThat(message.userId()).isEqualTo(member);
            assertThat(message.body()).isEqualTo("배드민턴 OWN 등급이 초급에서 중급으로 올랐어요.");
        });
    }

    // --- 도우미 ---

    private long game(long author, long... participants) {
        return save(author, club, participants);
    }

    private long save(long author, Long clubId, long... participants) {
        Instant start = endAt.minus(Duration.ofHours(2));
        Post post = Post.create(author, "정기 모임", Sport.BADMINTON, null, GwangjuRegions.BUK_GU, "체육관", start, endAt,
                null, 6, PostConditions.NONE, List.of(), "설명", start.minus(HOUR));
        if (clubId != null) {
            post.forClub(clubId, JoinScope.ANYONE);
        }
        Instant joinedAt = start.minus(HOUR);
        for (int i = 0; i < participants.length; i++) {
            post.confirmParticipant(joinedAt);
        }
        long postId = posts.saveAndFlush(post).getId();
        for (long participant : participants) {
            participations.saveAndFlush(Participation.confirm(postId, participant, joinedAt));
        }
        return postId;
    }

    private void requestAt(Instant now) {
        em.flush();
        requestService.process(now);
    }

    /** 참가자(작성자가 처음, 그다음은 신청한 순서)의 출석을 클럽장이 저장한다 */
    private ResultActions record(long postId, String... statuses) throws Exception {
        List<Long> ids = jdbc.queryForList("select user_id from participations where post_id = ? order by id",
                Long.class, postId);
        StringBuilder records = new StringBuilder(item(leader, statuses[0]));
        for (int i = 0; i < ids.size(); i++) {
            records.append(",").append(item(ids.get(i), statuses[i + 1]));
        }
        return as(leader, put("/v1/posts/{id}/attendance", postId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"records\": [" + records + "]}"));
    }

    private static String item(long userId, String status) {
        return "{\"userId\": %d, \"status\": \"%s\"}".formatted(userId, status);
    }

    private ResultActions assign(long postId, long deputy) throws Exception {
        return as(leader, put("/v1/posts/{id}/attendance/deputy", postId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"userId\": " + deputy + "}"));
    }

    private void vote(long postId, long voter, long target) {
        jdbc.update("insert into mvp_votes (post_id, voter_id, target_id) values (?, ?, ?)", postId, voter, target);
    }

    private void ownLevel(long userId, String recent) {
        jdbc.update("insert into own_levels (user_id, sport, level, recent) values (?, 'BADMINTON', 'BEGINNER', ?)",
                userId, recent);
    }

    private static Object utc(Instant instant) {
        return instant.atOffset(java.time.ZoneOffset.UTC);
    }

    private ResultActions as(long userId, MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.header("Authorization", "Bearer " + tokenProvider.issueAccess(userId).value()));
    }

    private List<org.assertj.core.groups.Tuple> roleChanges(long postId) {
        return sent(postId).stream().filter(message -> message.type() == NotificationType.CLUB_ROLE_CHANGED)
                .map(message -> tuple(message.userId(), message.title())).toList();
    }

    private List<NotificationMessage> sent(long postId) {
        return all().stream().filter(message -> message.postId() != null && message.postId() == postId).toList();
    }

    private List<NotificationMessage> all() {
        return Mockito.mockingDetails(notifications).getInvocations().stream()
                .map(call -> (NotificationMessage) call.getArgument(0)).toList();
    }
}
