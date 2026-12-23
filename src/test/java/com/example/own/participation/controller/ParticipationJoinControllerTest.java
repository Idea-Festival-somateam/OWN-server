package com.example.own.participation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.event.EventPayload;
import com.example.own.event.EventPublisher;
import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.participation.domain.Participation;
import com.example.own.participation.domain.ParticipationStatus;
import com.example.own.participation.repository.ParticipationRepository;
import com.example.own.participation.service.SportLevels;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostConditions;
import com.example.own.post.domain.PostStatus;
import com.example.own.post.repository.PostRepository;
import com.example.own.support.GwangjuRegions;
import com.example.own.support.UserRows;
import com.example.own.user.domain.Gender;
import com.example.own.user.domain.Level;
import com.example.own.user.domain.Sport;
import com.example.own.notification.service.NotificationMessage;
import com.example.own.notification.service.NotificationSender;
import com.example.own.post.domain.ClosedReason;
import jakarta.persistence.EntityManager;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** contracts/api/03-posts.md의 POST /v1/posts/{postId}/participations, PRD BR-09, BR-10, BR-02. */
@SpringBootTest
@Transactional
class ParticipationJoinControllerTest {

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    JwtTokenProvider tokenProvider;

    @Autowired
    PostRepository posts;

    @Autowired
    ParticipationRepository participations;

    @Autowired
    EntityManager em;

    @MockitoBean
    EventPublisher events;

    @MockitoBean
    NotificationSender notificationSender;

    @MockitoBean
    SportLevels sportLevels;

    MockMvc mvc;
    long authorId;
    long userId;
    long postId;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        authorId = UserRows.insert(jdbc, "셔틀콕");
        userId = UserRows.insert(jdbc, "스매시");
        when(sportLevels.levelOf(anyLong(), any(), any())).thenReturn(Optional.empty());
        postId = savePost(PostConditions.NONE);
    }

    /** 정원 6, 확정 1(작성자), 시작은 이틀 뒤, 마감은 시작과 같다. */
    private long savePost(PostConditions conditions) {
        Instant start = Instant.now().plus(Duration.ofDays(2));
        Post post = Post.create(authorId, "주말 배드민턴 초보 모임", Sport.BADMINTON, null, GwangjuRegions.BUK_GU, "운암동 국민체육센터",
                start, start.plus(Duration.ofHours(2)), null, 6, conditions, List.of(), "라켓 빌려드려요.", Instant.now());
        long id = posts.saveAndFlush(post).getId();
        em.clear();
        return id;
    }

    private void sql(String sql, Object... args) {
        em.flush();
        jdbc.update(sql, args);
        em.clear();
    }

    private Post storedPost() {
        em.flush();
        em.clear();
        return posts.findById(postId).orElseThrow();
    }

    private long newUser(String email, String nickname) {
        return UserRows.insert(jdbc, nickname);
    }

    private ResultActions join(long asUser) throws Exception {
        return mvc.perform(post("/v1/posts/" + postId + "/participations")
                .header("Authorization", "Bearer " + tokenProvider.issueAccess(asUser).value()));
    }

    private void assertRejected(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
        assertThat(participations.count()).isZero();
        verify(events, never()).publish(any());
    }

    // --- 성공 ---

    @Test
    void 신청하면_바로_확정되고_201과_계약_형식의_응답을_준다() throws Exception {
        join(userId)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.participationId").isNumber())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.post.postId").value(postId))
                .andExpect(jsonPath("$.post.status").value("OPEN"))
                .andExpect(jsonPath("$.post.closedReason").doesNotExist())
                .andExpect(jsonPath("$.post.confirmedCount").value(2))
                .andExpect(jsonPath("$.post.capacity").value(6))
                .andExpect(jsonPath("$.chatRoomId").value((Object) null));

        assertThat(storedPost().getConfirmedCount()).isEqualTo(2);
        Participation saved = participations.findByPostIdAndUserIdAndStatus(postId, userId, ParticipationStatus.CONFIRMED).orElseThrow();
        assertThat(saved.getStatus()).isEqualTo(ParticipationStatus.CONFIRMED);
    }

    @Test
    void 확정되면_participation_confirmed_이벤트를_발행한다() throws Exception {
        join(userId).andExpect(status().isCreated());

        verify(events).publish(new EventPayload.ParticipationConfirmed(postId, userId));
    }

    @Test
    void 사용자는_토큰에서_꺼내고_다른_사람의_이름으로_신청할_수_없다() throws Exception {
        long other = newUser("other@example.com", "다른사람");

        mvc.perform(post("/v1/posts/" + postId + "/participations?userId=" + other)
                        .header("Authorization", "Bearer " + tokenProvider.issueAccess(userId).value())
                        .contentType("application/json").content("{\"userId\": " + other + "}"))
                .andExpect(status().isCreated());

        assertThat(participations.existsByPostIdAndUserIdAndStatus(postId, userId, ParticipationStatus.CONFIRMED)).isTrue();
        assertThat(participations.existsByPostIdAndUserIdAndStatus(postId, other, ParticipationStatus.CONFIRMED)).isFalse();
    }

    @Test
    void 마지막_자리를_채우면_모집_완료_정원이_되고_POST_CLOSED_알림을_보낸다() throws Exception {
        sql("update posts set confirmed_count = 5 where id = ?", postId);

        join(userId)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.post.status").value("CLOSED"))
                .andExpect(jsonPath("$.post.closedReason").value("CAPACITY"))
                .andExpect(jsonPath("$.post.confirmedCount").value(6));

        assertThat(storedPost().getStatus()).isEqualTo(PostStatus.CLOSED);

        verify(notificationSender).send(
                NotificationMessage.participationConfirmed(
                        authorId,
                        postId,
                        "주말 배드민턴 초보 모임",
                        "스매시"
                )
        );

        verify(notificationSender).send(
                NotificationMessage.postClosed(
                        authorId,
                        postId,
                        "주말 배드민턴 초보 모임",
                        ClosedReason.CAPACITY
                )
        );
    }

    @Test
    void 마지막_자리를_채우면_모집_완료_정원이_된다() throws Exception {
        sql("update posts set confirmed_count = 5 where id = ?", postId);

        join(userId)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.post.status").value("CLOSED"))
                .andExpect(jsonPath("$.post.closedReason").value("CAPACITY"))
                .andExpect(jsonPath("$.post.confirmedCount").value(6));

        assertThat(storedPost().getStatus()).isEqualTo(PostStatus.CLOSED);
    }

    // --- 재신청과 재시도 ---

    @Test
    void 이미_확정된_사람이_다시_요청하면_200과_기존_참가_정보를_주고_늘어나지_않는다() throws Exception {
        String first = join(userId).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long participationId = Long.parseLong(com.jayway.jsonpath.JsonPath.read(first, "$.participationId").toString());

        join(userId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.participationId").value(participationId))
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.post.confirmedCount").value(2));

        assertThat(storedPost().getConfirmedCount()).isEqualTo(2);
        assertThat(participations.count()).isEqualTo(1);
        verify(events, times(1)).publish(any());
    }

    @Test
    void 마지막_자리를_채운_신청을_재시도해도_모집_중이_아님으로_실패하지_않고_200이다() throws Exception {
        sql("update posts set confirmed_count = 5 where id = ?", postId);
        join(userId).andExpect(status().isCreated());

        join(userId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.post.status").value("CLOSED"))
                .andExpect(jsonPath("$.post.confirmedCount").value(6));
    }

    @Test
    void 취소했던_사람은_마감_전이고_자리가_있으면_다시_신청할_수_있다() throws Exception {
        // 취소 기록만 있는 상태 (확정 기록은 없다)
        Participation cancelled = Participation.confirm(postId, userId, Instant.now());
        cancelled.cancel(Instant.now());
        participations.saveAndFlush(cancelled);
        em.clear();

        join(userId).andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("CONFIRMED"));

        assertThat(participations.count()).isEqualTo(2);
        assertThat(participations.existsByPostIdAndUserIdAndStatus(postId, userId, ParticipationStatus.CANCELLED)).isTrue();
        assertThat(participations.existsByPostIdAndUserIdAndStatus(postId, userId, ParticipationStatus.CONFIRMED)).isTrue();
    }

    // --- BR-09 순서의 거절 ---

    @Test
    void 작성자는_자기_글에_신청할_수_없다_OWN_POST() throws Exception {
        assertRejected(join(authorId), 409, "OWN_POST");
    }

    @Test
    void 모집_중이_아니면_POST_NOT_OPEN() throws Exception {
        for (String status : new String[] {"CLOSED", "CANCELLED", "ENDED"}) {
            sql("update posts set status = ?, closed_reason = ? where id = ?", status,
                    status.equals("CLOSED") ? "DEADLINE" : null, postId);
            assertRejected(join(userId), 409, "POST_NOT_OPEN");
        }
    }

    @Test
    void 종료_시간이_지났으면_자동_종료_전이라도_POST_NOT_OPEN() throws Exception {
        sql("update posts set start_at = ?, end_at = ?, deadline_at = ? where id = ?",
                Timestamp.from(Instant.now().minusSeconds(7200)), Timestamp.from(Instant.now().minusSeconds(60)),
                Timestamp.from(Instant.now().minusSeconds(7200)), postId);

        assertRejected(join(userId), 409, "POST_NOT_OPEN");
    }

    @Test
    void 마감_시간이_지났는데_자동_마감_전이면_DEADLINE_PASSED() throws Exception {
        sql("update posts set deadline_at = ? where id = ?", Timestamp.from(Instant.now().minusSeconds(60)), postId);

        assertRejected(join(userId), 409, "DEADLINE_PASSED");
        assertThat(storedPost().getConfirmedCount()).isEqualTo(1);
    }

    @Test
    void 정원이_이미_찼으면_CAPACITY_FULL() throws Exception {
        sql("update posts set confirmed_count = 6 where id = ?", postId);

        assertRejected(join(userId), 409, "CAPACITY_FULL");
        assertThat(storedPost().getConfirmedCount()).isEqualTo(6);
    }

    @Test
    void 이미_정원으로_닫힌_글은_POST_NOT_OPEN() throws Exception {
        sql("update posts set confirmed_count = 6, status = 'CLOSED', closed_reason = 'CAPACITY' where id = ?", postId);

        assertRejected(join(userId), 409, "POST_NOT_OPEN");
    }

    // --- 차단 (BR-25) ---

    private void block(long blocker, long blocked) {
        sql("insert into blocks (blocker_id, blocked_id, blocked_at) values (?, ?, '2026-12-21 00:00:00')", blocker, blocked);
    }

    @Test
    void 내가_차단한_사람의_글에는_신청할_수_없다_BLOCKED_USER() throws Exception {
        block(userId, authorId);

        assertRejected(join(userId), 403, "BLOCKED_USER");
        assertThat(storedPost().getConfirmedCount()).isEqualTo(1);
        verify(notificationSender, never()).send(any());
    }

    @Test
    void 나를_차단한_사람의_글에도_신청할_수_없다_BLOCKED_USER() throws Exception {
        block(authorId, userId);

        assertRejected(join(userId), 403, "BLOCKED_USER");
        assertThat(storedPost().getConfirmedCount()).isEqualTo(1);
        verify(notificationSender, never()).send(any());
    }

    @Test
    void 차단을_해제하면_신청할_수_있다() throws Exception {
        block(userId, authorId);
        assertRejected(join(userId), 403, "BLOCKED_USER");

        mvc.perform(delete("/v1/blocks/" + authorId)
                        .header("Authorization", "Bearer " + tokenProvider.issueAccess(userId).value()))
                .andExpect(status().isNoContent());

        join(userId).andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("CONFIRMED"));
        assertThat(storedPost().getConfirmedCount()).isEqualTo(2);
    }

    @Test
    void 서로_차단했으면_내_차단만_풀어도_아직_신청할_수_없다() throws Exception {
        block(userId, authorId);
        block(authorId, userId);

        mvc.perform(delete("/v1/blocks/" + authorId)
                        .header("Authorization", "Bearer " + tokenProvider.issueAccess(userId).value()))
                .andExpect(status().isNoContent());

        join(userId).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("BLOCKED_USER"));
        assertThat(participations.count()).isZero();
    }

    @Test
    void 이미_확정된_사람은_그_뒤에_차단_관계가_돼도_다시_요청하면_200과_기존_참가_정보를_준다() throws Exception {
        String first = join(userId).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long participationId = Long.parseLong(com.jayway.jsonpath.JsonPath.read(first, "$.participationId").toString());
        block(authorId, userId);

        join(userId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.participationId").value(participationId))
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.post.confirmedCount").value(2));

        assertThat(participations.count()).isEqualTo(1);
    }

    @Test
    void 취소했던_사람도_차단_관계가_되면_다시_신청할_수_없다() throws Exception {
        Participation cancelled = Participation.confirm(postId, userId, Instant.now());
        cancelled.cancel(Instant.now());
        participations.saveAndFlush(cancelled);
        block(authorId, userId);

        join(userId).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("BLOCKED_USER"));
        assertThat(participations.existsByPostIdAndUserIdAndStatus(postId, userId, ParticipationStatus.CONFIRMED)).isFalse();
    }

    @Test
    void 작성자가_아닌_참가자와_차단_관계인_것은_신청을_막지_않는다() throws Exception {
        long participant = newUser("other@example.com", "다른사람");
        join(participant).andExpect(status().isCreated());
        block(userId, participant);

        join(userId).andExpect(status().isCreated());
    }

    // --- 참가 조건 (BR-02) ---

    @Test
    void 성별이_다르면_403_CONDITION_NOT_MET_gender() throws Exception {
        postId = savePost(new PostConditions(null, null, Gender.MALE, null, null, null));

        assertRejected(join(userId), 403, "CONDITION_NOT_MET");
        join(userId).andExpect(jsonPath("$.details[0].field").value("gender"));
    }

    @Test
    void 성별이_맞으면_신청할_수_있다() throws Exception {
        postId = savePost(new PostConditions(null, null, Gender.FEMALE, null, null, null));

        join(userId).andExpect(status().isCreated());
    }

    @Test
    void 나이가_범위_밖이면_403_CONDITION_NOT_MET_age() throws Exception {
        // 신청자는 2000-01-01생이라 모임 날 만 26세
        postId = savePost(new PostConditions(null, null, null, 30, 39, null));

        assertRejected(join(userId), 403, "CONDITION_NOT_MET");
        join(userId).andExpect(jsonPath("$.details[0].field").value("age"))
                .andExpect(jsonPath("$.details[0].reason").value("OUT_OF_RANGE"));
    }

    @Test
    void 나이가_범위_안이면_신청할_수_있다() throws Exception {
        postId = savePost(new PostConditions(null, null, null, 20, 29, null));

        join(userId).andExpect(status().isCreated());
    }

    @Test
    void 수준_조건이_있는데_그_종목_수준을_정하지_않았으면_409_LEVEL_NOT_SET() throws Exception {
        postId = savePost(new PostConditions(Level.BEGINNER, Level.INTERMEDIATE, null, null, null, null));

        assertRejected(join(userId), 409, "LEVEL_NOT_SET");
    }

    @Test
    void 수준이_범위_안이면_신청할_수_있고_밖이면_403이다() throws Exception {
        postId = savePost(new PostConditions(Level.BEGINNER, Level.INTERMEDIATE, null, null, null, null));

        when(sportLevels.levelOf(userId, Sport.BADMINTON, null)).thenReturn(Optional.of(Level.ADVANCED));
        assertRejected(join(userId), 403, "CONDITION_NOT_MET");
        join(userId).andExpect(jsonPath("$.details[0].field").value("level"))
                .andExpect(jsonPath("$.details[0].reason").value("OUT_OF_RANGE"));

        when(sportLevels.levelOf(userId, Sport.BADMINTON, null)).thenReturn(Optional.of(Level.INTERMEDIATE));
        join(userId).andExpect(status().isCreated());
    }

    @Test
    void 수준_조건이_없으면_수준을_몰라도_신청할_수_있다() throws Exception {
        join(userId).andExpect(status().isCreated());
    }

    // --- 권한과 없는 대상 ---

    @Test
    void 토큰이_없으면_401() throws Exception {
        mvc.perform(post("/v1/posts/" + postId + "/participations"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        assertThat(participations.count()).isZero();
    }

    @Test
    void 없는_글이면_404_POST_NOT_FOUND() throws Exception {
        mvc.perform(post("/v1/posts/" + (postId + 9999) + "/participations")
                        .header("Authorization", "Bearer " + tokenProvider.issueAccess(userId).value()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("POST_NOT_FOUND"));
    }

    @Test
    void 존재하지_않는_사용자의_토큰이면_404_USER_NOT_FOUND() throws Exception {
        assertRejected(join(userId + 9999), 404, "USER_NOT_FOUND");
    }

    // --- DB 유니크 제약 (PRD 13장, 6.4) ---

    @Test
    void 같은_사람의_확정_참가가_두_개_저장되면_DB가_거부한다() {
        participations.saveAndFlush(Participation.confirm(postId, userId, Instant.now()));

        assertThatThrownBy(() -> participations.saveAndFlush(Participation.confirm(postId, userId, Instant.now())))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void 취소_기록은_같은_사람이_여러_개_있을_수_있다() {
        for (int i = 0; i < 3; i++) {
            Participation p = Participation.confirm(postId, userId, Instant.now());
            p.cancel(Instant.now());
            participations.saveAndFlush(p);
        }
        participations.saveAndFlush(Participation.confirm(postId, userId, Instant.now()));

        assertThat(participations.count()).isEqualTo(4);
    }

    @Test
    void 다른_모집글이면_같은_사람이_각각_확정될_수_있다() {
        long otherPost = savePost(PostConditions.NONE);
        participations.saveAndFlush(Participation.confirm(postId, userId, Instant.now()));

        participations.saveAndFlush(Participation.confirm(otherPost, userId, Instant.now()));

        assertThat(participations.count()).isEqualTo(2);
    }
}
