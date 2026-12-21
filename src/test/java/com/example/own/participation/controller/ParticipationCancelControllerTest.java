package com.example.own.participation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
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
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostConditions;
import com.example.own.post.domain.PostStatus;
import com.example.own.post.repository.PostRepository;
import com.example.own.support.UserRows;
import com.example.own.user.domain.Region;
import com.example.own.user.domain.Sport;
import jakarta.persistence.EntityManager;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** contracts/api/03-posts.md의 DELETE /v1/posts/{postId}/participations/me, PRD BR-11, BR-12, 6장. */
@SpringBootTest
@Transactional
class ParticipationCancelControllerTest {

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

    MockMvc mvc;
    long authorId;
    long userId;
    long postId;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        authorId = UserRows.insert(jdbc, "author@example.com", "셔틀콕");
        userId = UserRows.insert(jdbc, "user@example.com", "스매시");
        postId = savePost();
    }

    /** 정원 6, 시작은 이틀 뒤, 마감은 시작과 같다. 확정 인원은 작성자 1명이다. */
    private long savePost() {
        Instant start = Instant.now().plus(Duration.ofDays(2));
        Post post = Post.create(authorId, "주말 배드민턴 초보 모임", Sport.BADMINTON, null, Region.BUK_GU, "운암동 국민체육센터",
                start, start.plus(Duration.ofHours(2)), null, 6, PostConditions.NONE, List.of(), "라켓 빌려드려요.", Instant.now());
        long id = posts.saveAndFlush(post).getId();
        em.clear();
        return id;
    }

    /** 사용자를 확정 참가자로 만든다 (확정 인원도 함께 올린다). */
    private long confirm(long user) {
        em.flush();
        Participation saved = participations.saveAndFlush(Participation.confirm(postId, user, Instant.now()));
        jdbc.update("update posts set confirmed_count = confirmed_count + 1 where id = ?", postId);
        em.clear();
        return saved.getId();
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

    private ResultActions cancel(long asUser) throws Exception {
        return mvc.perform(delete("/v1/posts/" + postId + "/participations/me")
                .header("Authorization", "Bearer " + tokenProvider.issueAccess(asUser).value()));
    }

    private ResultActions join(long asUser) throws Exception {
        return mvc.perform(post("/v1/posts/" + postId + "/participations")
                .header("Authorization", "Bearer " + tokenProvider.issueAccess(asUser).value()));
    }

    // --- 성공 ---

    @Test
    void 마감_전에_취소하면_200과_CANCELLED와_줄어든_모집글_상태를_준다() throws Exception {
        confirm(userId);

        cancel(userId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.post.postId").value(postId))
                .andExpect(jsonPath("$.post.status").value("OPEN"))
                .andExpect(jsonPath("$.post.closedReason").doesNotExist())
                .andExpect(jsonPath("$.post.confirmedCount").value(1))
                .andExpect(jsonPath("$.post.capacity").value(6));

        assertThat(storedPost().getConfirmedCount()).isEqualTo(1);
        assertThat(participations.existsByPostIdAndUserIdAndStatus(postId, userId, ParticipationStatus.CONFIRMED)).isFalse();
        assertThat(participations.existsByPostIdAndUserIdAndStatus(postId, userId, ParticipationStatus.CANCELLED)).isTrue();
    }

    @Test
    void 취소하면_participation_cancelled_이벤트를_USER_CANCELLED_사유로_발행한다() throws Exception {
        confirm(userId);

        cancel(userId).andExpect(status().isOk());

        verify(events).publish(new EventPayload.ParticipationCancelled(postId, userId, EventPayload.CancelReason.USER_CANCELLED));
    }

    @Test
    void 정원으로_닫힌_글에서_취소하면_자리가_나서_다시_모집_중이_된다() throws Exception {
        confirm(userId);
        sql("update posts set confirmed_count = 6, status = 'CLOSED', closed_reason = 'CAPACITY' where id = ?", postId);

        cancel(userId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.post.status").value("OPEN"))
                .andExpect(jsonPath("$.post.closedReason").doesNotExist())
                .andExpect(jsonPath("$.post.confirmedCount").value(5));

        assertThat(storedPost().getStatus()).isEqualTo(PostStatus.OPEN);
    }

    @Test
    void 정원이_차지_않은_모집_중인_글에서_취소해도_모집_중_그대로다() throws Exception {
        confirm(userId);
        confirm(UserRows.insert(jdbc, "third@example.com", "세번째"));

        cancel(userId).andExpect(status().isOk()).andExpect(jsonPath("$.post.status").value("OPEN"))
                .andExpect(jsonPath("$.post.confirmedCount").value(2));
    }

    // --- 재신청 (BR-12) ---

    @Test
    void 취소한_사람이_마감_전이고_자리가_있으면_다시_신청할_수_있다() throws Exception {
        long firstId = confirm(userId);
        cancel(userId).andExpect(status().isOk());

        String body = join(userId).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.post.confirmedCount").value(2))
                .andReturn().getResponse().getContentAsString();

        long secondId = Long.parseLong(com.jayway.jsonpath.JsonPath.read(body, "$.participationId").toString());
        assertThat(secondId).isNotEqualTo(firstId);
        assertThat(participations.count()).isEqualTo(2);
    }

    @Test
    void 취소_뒤_다시_신청하고_또_취소해도_인원이_맞는다() throws Exception {
        confirm(userId);
        for (int i = 0; i < 3; i++) {
            cancel(userId).andExpect(status().isOk()).andExpect(jsonPath("$.post.confirmedCount").value(1));
            join(userId).andExpect(status().isCreated()).andExpect(jsonPath("$.post.confirmedCount").value(2));
        }

        assertThat(storedPost().getConfirmedCount()).isEqualTo(2);
    }

    @Test
    void 정원으로_닫혔다가_취소로_열린_자리에_다른_사람이_신청할_수_있다() throws Exception {
        confirm(userId);
        sql("update posts set confirmed_count = 6, status = 'CLOSED', closed_reason = 'CAPACITY' where id = ?", postId);
        long newcomer = UserRows.insert(jdbc, "new@example.com", "새사람");

        join(newcomer).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("POST_NOT_OPEN"));
        cancel(userId).andExpect(status().isOk());
        join(newcomer).andExpect(status().isCreated()).andExpect(jsonPath("$.post.status").value("CLOSED"))
                .andExpect(jsonPath("$.post.closedReason").value("CAPACITY"));
    }

    // --- 재시도 ---

    @Test
    void 이미_취소했으면_200과_현재_상태를_주고_인원과_이벤트는_그대로다() throws Exception {
        confirm(userId);
        cancel(userId).andExpect(status().isOk());

        cancel(userId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.post.confirmedCount").value(1));

        assertThat(storedPost().getConfirmedCount()).isEqualTo(1);
        verify(events, times(1)).publish(any());
    }

    @Test
    void 마감이_지난_뒤에도_이미_취소한_사람의_재요청은_200이다() throws Exception {
        confirm(userId);
        cancel(userId).andExpect(status().isOk());
        sql("update posts set deadline_at = ? where id = ?", Timestamp.from(Instant.now().minusSeconds(60)), postId);

        cancel(userId).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    // --- 거절 ---

    @Test
    void 마감_시간이_지났으면_409_CANCEL_DEADLINE_PASSED이고_바뀌지_않는다() throws Exception {
        confirm(userId);
        sql("update posts set deadline_at = ? where id = ?", Timestamp.from(Instant.now().minusSeconds(60)), postId);

        cancel(userId).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CANCEL_DEADLINE_PASSED"));

        assertThat(storedPost().getConfirmedCount()).isEqualTo(2);
        assertThat(participations.existsByPostIdAndUserIdAndStatus(postId, userId, ParticipationStatus.CONFIRMED)).isTrue();
        verify(events, never()).publish(any());
    }

    @Test
    void 마감으로_닫힌_글은_자동_마감_뒤에도_취소할_수_없고_모집_중이_되지_않는다() throws Exception {
        confirm(userId);
        sql("update posts set status = 'CLOSED', closed_reason = 'DEADLINE', deadline_at = ? where id = ?",
                Timestamp.from(Instant.now().minusSeconds(60)), postId);

        cancel(userId).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CANCEL_DEADLINE_PASSED"));

        assertThat(storedPost().getStatus()).isEqualTo(PostStatus.CLOSED);
    }

    @Test
    void 마감_시간_정각에는_취소할_수_없고_1초_전에는_할_수_있다() throws Exception {
        confirm(userId);
        sql("update posts set deadline_at = ? where id = ?", Timestamp.from(Instant.now().plusSeconds(30)), postId);
        cancel(userId).andExpect(status().isOk());

        long other = UserRows.insert(jdbc, "other@example.com", "다른사람");
        confirm(other);
        sql("update posts set deadline_at = ? where id = ?", Timestamp.from(Instant.now()), postId);
        cancel(other).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CANCEL_DEADLINE_PASSED"));
    }

    @Test
    void 참가한_적이_없으면_404_NOT_PARTICIPATING() throws Exception {
        cancel(userId).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_PARTICIPATING"));
        verify(events, never()).publish(any());
    }

    @Test
    void 작성자는_참가자가_아니라서_404_NOT_PARTICIPATING이고_글은_그대로다() throws Exception {
        cancel(authorId).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_PARTICIPATING"));

        assertThat(storedPost().getConfirmedCount()).isEqualTo(1);
    }

    @Test
    void 남의_참가는_취소할_수_없다_토큰의_사용자의_참가만_다룬다() throws Exception {
        confirm(userId);
        long other = UserRows.insert(jdbc, "other@example.com", "다른사람");

        cancel(other).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_PARTICIPATING"));

        assertThat(participations.existsByPostIdAndUserIdAndStatus(postId, userId, ParticipationStatus.CONFIRMED)).isTrue();
        assertThat(storedPost().getConfirmedCount()).isEqualTo(2);
    }

    @Test
    void 토큰이_없으면_401() throws Exception {
        mvc.perform(delete("/v1/posts/" + postId + "/participations/me"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void 없는_글이면_404_POST_NOT_FOUND() throws Exception {
        mvc.perform(delete("/v1/posts/" + (postId + 9999) + "/participations/me")
                        .header("Authorization", "Bearer " + tokenProvider.issueAccess(userId).value()))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("POST_NOT_FOUND"));
    }

    @Test
    void 모집_취소된_글에서도_마감_전이면_내_참가를_취소할_수_있고_글은_취소_상태_그대로다() throws Exception {
        confirm(userId);
        sql("update posts set status = 'CANCELLED' where id = ?", postId);

        cancel(userId).andExpect(status().isOk()).andExpect(jsonPath("$.post.status").value("CANCELLED"));

        assertThat(storedPost().getStatus()).isEqualTo(PostStatus.CANCELLED);
    }
}
