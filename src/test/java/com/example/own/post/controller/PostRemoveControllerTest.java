package com.example.own.post.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.event.EventPayload;
import com.example.own.event.EventPublisher;
import com.example.own.global.security.jwt.JwtTokenProvider;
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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** contracts/api/03-posts.md의 DELETE /v1/posts/{postId}, POST /v1/posts/{postId}/cancel, PRD BR-07. */
@SpringBootTest
@Transactional
class PostRemoveControllerTest {

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    JwtTokenProvider tokenProvider;

    @Autowired
    PostRepository posts;

    @Autowired
    EntityManager em;

    @MockitoBean
    EventPublisher events;

    MockMvc mvc;
    long authorId;
    long otherId;
    long postId;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        authorId = UserRows.insert(jdbc, "author@example.com", "셔틀콕");
        otherId = UserRows.insert(jdbc, "other@example.com", "스매시");
        postId = savePost();
    }

    /** 확정 인원 1(작성자뿐), 시작은 이틀 뒤. */
    private long savePost() {
        Instant start = Instant.now().plus(Duration.ofDays(2));
        Post post = Post.create(authorId, "주말 배드민턴 초보 모임", Sport.BADMINTON, null, Region.BUK_GU, "운암동 국민체육센터",
                start, start.plus(Duration.ofHours(2)), null, 6, PostConditions.NONE, List.of("https://a/1.jpg"),
                "라켓 빌려드려요.", Instant.now());
        long id = posts.saveAndFlush(post).getId();
        em.clear();
        return id;
    }

    private void sql(String sql, Object... args) {
        em.flush();
        jdbc.update(sql, args);
        em.clear();
    }

    private void withParticipants() {
        sql("update posts set confirmed_count = 3 where id = ?", postId);
    }

    private void started() {
        sql("update posts set start_at = ?, end_at = ?, deadline_at = ? where id = ?",
                Timestamp.from(Instant.now().minusSeconds(600)), Timestamp.from(Instant.now().plusSeconds(3600)),
                Timestamp.from(Instant.now().minusSeconds(600)), postId);
    }

    private boolean exists() {
        em.flush();
        em.clear();
        return posts.findById(postId).isPresent();
    }

    private Post reload() {
        em.flush();
        em.clear();
        return posts.findById(postId).orElseThrow();
    }

    private ResultActions send(MockHttpServletRequestBuilder request, long asUser) throws Exception {
        return mvc.perform(request.header("Authorization", "Bearer " + tokenProvider.issueAccess(asUser).value()));
    }

    private ResultActions removePost(long asUser) throws Exception {
        return send(delete("/v1/posts/" + postId), asUser);
    }

    private ResultActions cancel(String json, long asUser) throws Exception {
        MockHttpServletRequestBuilder request = post("/v1/posts/" + postId + "/cancel");
        if (json != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(json);
        }
        return send(request, asUser);
    }

    private void assertRejected(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }

    // --- 삭제 ---

    @Test
    void 참가자가_없고_시작_전이면_삭제하고_204를_준다() throws Exception {
        removePost(authorId).andExpect(status().isNoContent());

        assertThat(exists()).isFalse();
        verify(events).publish(new EventPayload.PostDeleted(postId));
    }

    @Test
    void 삭제하면_사진_기록도_함께_지워지고_상세_조회는_404다() throws Exception {
        removePost(authorId).andExpect(status().isNoContent());
        em.flush();

        assertThat(jdbc.queryForObject("select count(*) from post_images where post_id = ?", Integer.class, postId)).isZero();
        mvc.perform(get("/v1/posts/" + postId)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("POST_NOT_FOUND"));
    }

    @Test
    void 모집_완료로_닫혔어도_참가자가_없으면_삭제할_수_있다() throws Exception {
        sql("update posts set status = 'CLOSED', closed_reason = 'DEADLINE' where id = ?", postId);

        removePost(authorId).andExpect(status().isNoContent());
        assertThat(exists()).isFalse();
    }

    @Test
    void 참가자가_있으면_409_POST_HAS_PARTICIPANTS이고_지워지지_않는다() throws Exception {
        withParticipants();

        assertRejected(removePost(authorId), 409, "POST_HAS_PARTICIPANTS");

        assertThat(exists()).isTrue();
        verify(events, never()).publish(any());
    }

    @Test
    void 이미_시작했으면_409_POST_ALREADY_STARTED이고_지워지지_않는다() throws Exception {
        started();

        assertRejected(removePost(authorId), 409, "POST_ALREADY_STARTED");

        assertThat(exists()).isTrue();
        verify(events, never()).publish(any());
    }

    @Test
    void 시작했고_참가자도_있으면_시작_여부를_먼저_알려_준다() throws Exception {
        withParticipants();
        started();

        assertRejected(removePost(authorId), 409, "POST_ALREADY_STARTED");
    }

    @Test
    void 시작_시간_정각이면_이미_시작한_것으로_본다() throws Exception {
        // 시작 시간이 지금보다 아주 조금 전
        sql("update posts set start_at = ?, end_at = ?, deadline_at = ? where id = ?",
                Timestamp.from(Instant.now().minusMillis(5)), Timestamp.from(Instant.now().plusSeconds(3600)),
                Timestamp.from(Instant.now().minusMillis(5)), postId);

        assertRejected(removePost(authorId), 409, "POST_ALREADY_STARTED");
    }

    @Test
    void 삭제는_작성자가_아니면_403_NOT_POST_AUTHOR이고_지워지지_않는다() throws Exception {
        assertRejected(removePost(otherId), 403, "NOT_POST_AUTHOR");

        assertThat(exists()).isTrue();
        verify(events, never()).publish(any());
    }

    @Test
    void 삭제는_토큰이_없으면_401() throws Exception {
        mvc.perform(delete("/v1/posts/" + postId)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        assertThat(exists()).isTrue();
    }

    @Test
    void 없는_글을_삭제하면_404_POST_NOT_FOUND() throws Exception {
        assertRejected(send(delete("/v1/posts/" + (postId + 9999)), authorId), 404, "POST_NOT_FOUND");
    }

    @Test
    void 두_번_삭제하면_두_번째는_404다() throws Exception {
        removePost(authorId).andExpect(status().isNoContent());
        em.flush();
        em.clear();

        assertRejected(removePost(authorId), 404, "POST_NOT_FOUND");
    }

    // --- 모집 취소 ---

    @Test
    void 참가자가_있고_시작_전이면_취소하고_CANCELLED_PostDetail을_준다() throws Exception {
        withParticipants();

        cancel("{\"reason\": \"비가 와서 취소해요\"}", authorId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.postId").value(postId))
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.closedReason").doesNotExist())
                .andExpect(jsonPath("$.confirmedCount").value(3))
                .andExpect(jsonPath("$.joinable.available").value(false));

        assertThat(reload().getStatus()).isEqualTo(PostStatus.CANCELLED);
        verify(events).publish(new EventPayload.PostCancelled(postId));
    }

    @Test
    void 취소된_글도_상세_조회에서_CANCELLED로_보인다() throws Exception {
        withParticipants();
        cancel("{}", authorId).andExpect(status().isOk());
        em.flush();
        em.clear();

        mvc.perform(get("/v1/posts/" + postId)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    void 사유는_선택이라_본문이_없어도_취소된다() throws Exception {
        withParticipants();

        cancel(null, authorId).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    void 사유가_비어_있거나_null이어도_취소된다() throws Exception {
        withParticipants();

        cancel("{\"reason\": null}", authorId).andExpect(status().isOk());
    }

    @Test
    void 사유_100자는_되고_101자는_400_INVALID_REQUEST이고_취소되지_않는다() throws Exception {
        withParticipants();

        assertRejected(cancel("{\"reason\": \"" + "가".repeat(101) + "\"}", authorId), 400, "INVALID_REQUEST");
        assertThat(reload().getStatus()).isEqualTo(PostStatus.OPEN);
        verify(events, never()).publish(any());

        cancel("{\"reason\": \"" + "가".repeat(100) + "\"}", authorId).andExpect(status().isOk());
    }

    @Test
    void 정원이_차서_닫힌_글도_취소할_수_있다() throws Exception {
        sql("update posts set status = 'CLOSED', closed_reason = 'CAPACITY', confirmed_count = 6 where id = ?", postId);

        cancel("{}", authorId).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    void 참가자가_없으면_409_POST_HAS_NO_PARTICIPANTS이고_취소되지_않는다() throws Exception {
        assertRejected(cancel("{}", authorId), 409, "POST_HAS_NO_PARTICIPANTS");

        assertThat(reload().getStatus()).isEqualTo(PostStatus.OPEN);
        verify(events, never()).publish(any());
    }

    @Test
    void 이미_시작했으면_409_POST_ALREADY_STARTED() throws Exception {
        withParticipants();
        started();

        assertRejected(cancel("{}", authorId), 409, "POST_ALREADY_STARTED");
        assertThat(reload().getStatus()).isEqualTo(PostStatus.OPEN);
    }

    @Test
    void 이미_취소한_글을_다시_취소하면_409_POST_NOT_EDITABLE() throws Exception {
        withParticipants();
        cancel("{}", authorId).andExpect(status().isOk());

        assertRejected(cancel("{}", authorId), 409, "POST_NOT_EDITABLE");
    }

    @Test
    void 종료된_글은_409_POST_NOT_EDITABLE() throws Exception {
        withParticipants();
        sql("update posts set status = 'ENDED' where id = ?", postId);

        assertRejected(cancel("{}", authorId), 409, "POST_NOT_EDITABLE");
    }

    @Test
    void 종료_시간이_지났으면_자동_종료_전이라도_POST_NOT_EDITABLE() throws Exception {
        withParticipants();
        sql("update posts set start_at = ?, end_at = ?, deadline_at = ? where id = ?",
                Timestamp.from(Instant.now().minusSeconds(7200)), Timestamp.from(Instant.now().minusSeconds(60)),
                Timestamp.from(Instant.now().minusSeconds(7200)), postId);

        assertRejected(cancel("{}", authorId), 409, "POST_NOT_EDITABLE");
    }

    @Test
    void 취소는_작성자가_아니면_403_NOT_POST_AUTHOR이고_취소되지_않는다() throws Exception {
        withParticipants();

        assertRejected(cancel("{}", otherId), 403, "NOT_POST_AUTHOR");

        assertThat(reload().getStatus()).isEqualTo(PostStatus.OPEN);
        verify(events, never()).publish(any());
    }

    @Test
    void 취소는_토큰이_없으면_401() throws Exception {
        withParticipants();

        mvc.perform(post("/v1/posts/" + postId + "/cancel").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void 없는_글을_취소하면_404_POST_NOT_FOUND() throws Exception {
        assertRejected(send(post("/v1/posts/" + (postId + 9999) + "/cancel"), authorId), 404, "POST_NOT_FOUND");
    }

    @Test
    void 취소된_글은_수정할_수_없고_모집_중으로_돌아갈_수_없다() throws Exception {
        withParticipants();
        cancel("{}", authorId).andExpect(status().isOk());
        em.flush();
        em.clear();

        assertRejected(send(patch("/v1/posts/" + postId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"capacity\": 10}"), authorId), 409, "POST_NOT_EDITABLE");
        assertThat(reload().getStatus()).isEqualTo(PostStatus.CANCELLED);
    }

    @Test
    void 취소된_글은_삭제도_할_수_없다_참가자가_남아_있다() throws Exception {
        withParticipants();
        cancel("{}", authorId).andExpect(status().isOk());
        em.flush();
        em.clear();

        assertRejected(removePost(authorId), 409, "POST_HAS_PARTICIPANTS");
    }
}
