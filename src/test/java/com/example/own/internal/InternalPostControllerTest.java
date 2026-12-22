package com.example.own.internal;

import static org.hamcrest.Matchers.endsWith;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.global.config.ClockConfig;
import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.internal.security.InternalTokenFilter;
import com.example.own.participation.domain.Participation;
import com.example.own.participation.repository.ParticipationRepository;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostConditions;
import com.example.own.post.repository.PostRepository;
import com.example.own.support.UserRows;
import com.example.own.user.domain.Region;
import com.example.own.user.domain.Sport;
import jakarta.persistence.EntityManager;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/**
 * GET /internal/v1/posts/{postId}/chat-membership, GET /internal/v1/posts/{postId}/summary
 * (contracts/api/07-server-to-server.md, PRD BR-21).
 */
@SpringBootTest
@Transactional
class InternalPostControllerTest {

    static final String TOKEN = "test-internal-token";
    /** auto_increment와 겹치지 않는 없는 ID */
    static final long MISSING_ID = Long.MAX_VALUE;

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

    MockMvc mvc;
    long authorId;
    long userId;
    long postId;
    Instant start;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        authorId = UserRows.insert(jdbc, "author@example.com", "셔틀콕");
        userId = UserRows.insert(jdbc, "user@example.com", "스매시");
        start = Instant.now().plus(Duration.ofDays(2)).truncatedTo(ChronoUnit.SECONDS);
        Post post = Post.create(authorId, "주말 배드민턴 초보 모임", Sport.BADMINTON, null, Region.BUK_GU, "운암동 국민체육센터",
                start, start.plus(Duration.ofHours(2)), null, 6, PostConditions.NONE, List.of(), "라켓 빌려드려요.",
                Instant.now());
        postId = posts.saveAndFlush(post).getId();
        em.clear();
    }

    // ---------- chat-membership ----------

    @Test
    void 작성자는_AUTHOR_멤버다() throws Exception {
        membership(authorId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.postId").value(postId))
                .andExpect(jsonPath("$.postStatus").value("OPEN"))
                .andExpect(jsonPath("$.member").value(true))
                .andExpect(jsonPath("$.role").value("AUTHOR"))
                .andExpect(jsonPath("$.readOnly").value(false))
                .andExpect(jsonPath("$.closed").value(false))
                .andExpect(jsonPath("$.length()").value(6));
    }

    @Test
    void 확정_참가자는_PARTICIPANT_멤버다() throws Exception {
        confirm(userId);

        membership(userId)
                .andExpect(jsonPath("$.member").value(true))
                .andExpect(jsonPath("$.role").value("PARTICIPANT"))
                .andExpect(jsonPath("$.readOnly").value(false))
                .andExpect(jsonPath("$.closed").value(false));
    }

    @Test
    void 참가하지_않은_사람은_NONE이다() throws Exception {
        membership(userId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.member").value(false))
                .andExpect(jsonPath("$.role").value("NONE"));
    }

    @Test
    void 참가를_취소한_사람은_NONE이다() throws Exception {
        long participationId = confirm(userId);
        Participation participation = participations.findById(participationId).orElseThrow();
        participation.cancel(Instant.now());
        participations.saveAndFlush(participation);
        em.clear();

        membership(userId)
                .andExpect(jsonPath("$.member").value(false))
                .andExpect(jsonPath("$.role").value("NONE"));
    }

    @Test
    void 취소_뒤_다시_참가하면_다시_PARTICIPANT다() throws Exception {
        long first = confirm(userId);
        Participation participation = participations.findById(first).orElseThrow();
        participation.cancel(Instant.now());
        participations.saveAndFlush(participation);
        em.clear();
        confirm(userId);

        membership(userId).andExpect(jsonPath("$.role").value("PARTICIPANT"));
    }

    @Test
    void 없는_회원은_NONE이다() throws Exception {
        membership(MISSING_ID)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.member").value(false))
                .andExpect(jsonPath("$.role").value("NONE"));
    }

    @Test
    void 종료된_글은_readOnly다() throws Exception {
        confirm(userId);
        sql("update posts set status = 'ENDED' where id = ?", postId);

        membership(userId)
                .andExpect(jsonPath("$.postStatus").value("ENDED"))
                .andExpect(jsonPath("$.member").value(true))
                .andExpect(jsonPath("$.readOnly").value(true))
                .andExpect(jsonPath("$.closed").value(false));
    }

    @Test
    void 종료_시간이_지났으면_자동_종료_전이어도_readOnly다() throws Exception {
        Instant past = Instant.now().minus(Duration.ofHours(1));
        sql("update posts set start_at = ?, end_at = ?, deadline_at = ? where id = ?",
                Timestamp.from(past.minus(Duration.ofHours(2))), Timestamp.from(past),
                Timestamp.from(past.minus(Duration.ofHours(2))), postId);

        membership(authorId)
                .andExpect(jsonPath("$.postStatus").value("ENDED"))
                .andExpect(jsonPath("$.readOnly").value(true))
                .andExpect(jsonPath("$.closed").value(false));
    }

    @Test
    void 모집_취소된_글은_closed다() throws Exception {
        confirm(userId);
        sql("update posts set status = 'CANCELLED' where id = ?", postId);

        membership(userId)
                .andExpect(jsonPath("$.postStatus").value("CANCELLED"))
                .andExpect(jsonPath("$.closed").value(true))
                .andExpect(jsonPath("$.readOnly").value(false));
        membership(authorId)
                .andExpect(jsonPath("$.role").value("AUTHOR"))
                .andExpect(jsonPath("$.closed").value(true));
    }

    @Test
    void 마감_시간이_지난_모집_중_글은_CLOSED로_준다() throws Exception {
        Instant past = Instant.now().minus(Duration.ofMinutes(1));
        sql("update posts set deadline_at = ? where id = ?", Timestamp.from(past), postId);

        membership(authorId)
                .andExpect(jsonPath("$.postStatus").value("CLOSED"))
                .andExpect(jsonPath("$.readOnly").value(false))
                .andExpect(jsonPath("$.closed").value(false));
    }

    @Test
    void 없거나_삭제된_글이면_404_POST_NOT_FOUND() throws Exception {
        expect404(membership(authorId, MISSING_ID));
    }

    @Test
    void userId가_없거나_숫자가_아니면_400() throws Exception {
        internal(get("/internal/v1/posts/" + postId + "/chat-membership"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        internal(get("/internal/v1/posts/" + postId + "/chat-membership").param("userId", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    void 취소된_글은_종료_시간이_지나도_closed이고_readOnly가_아니다() throws Exception {
        confirm(userId);
        endInPast();
        sql("update posts set status = 'CANCELLED' where id = ?", postId);

        membership(userId)
                .andExpect(jsonPath("$.postStatus").value("CANCELLED"))
                .andExpect(jsonPath("$.closed").value(true))
                .andExpect(jsonPath("$.readOnly").value(false));
        summary(postId).andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    void 정원이_차서_모집_완료된_글도_종료_시간이_지나면_readOnly다() throws Exception {
        sql("update posts set status = 'CLOSED', closed_reason = 'CAPACITY' where id = ?", postId);
        membership(authorId).andExpect(jsonPath("$.postStatus").value("CLOSED"))
                .andExpect(jsonPath("$.readOnly").value(false));
        summary(postId).andExpect(jsonPath("$.status").value("CLOSED"));

        endInPast();

        membership(authorId)
                .andExpect(jsonPath("$.postStatus").value("ENDED"))
                .andExpect(jsonPath("$.role").value("AUTHOR"))
                .andExpect(jsonPath("$.readOnly").value(true));
    }

    @Test
    void 실제로_삭제한_글은_404다() throws Exception {
        em.flush();
        posts.deleteById(postId);
        em.flush();
        em.clear();

        expect404(membership(authorId));
        expect404(summary(postId));
    }

    // ---------- summary ----------

    @Test
    void 모임_요약을_준다() throws Exception {
        summary(postId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.postId").value(postId))
                .andExpect(jsonPath("$.authorId").value(authorId))
                .andExpect(jsonPath("$.title").value("주말 배드민턴 초보 모임"))
                .andExpect(jsonPath("$.startAt").value(ClockConfig.toSeoul(start).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)))
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.length()").value(5));
    }

    @Test
    void 요약의_시작_시간은_서울_시간이다() throws Exception {
        summary(postId).andExpect(jsonPath("$.startAt").value(endsWith("+09:00")));
    }

    @Test
    void 요약의_상태도_서버_시간_기준이다() throws Exception {
        Instant past = Instant.now().minus(Duration.ofHours(1));
        sql("update posts set start_at = ?, end_at = ?, deadline_at = ? where id = ?",
                Timestamp.from(past.minus(Duration.ofHours(2))), Timestamp.from(past),
                Timestamp.from(past.minus(Duration.ofHours(2))), postId);

        summary(postId).andExpect(jsonPath("$.status").value("ENDED"));
    }

    @Test
    void 요약도_없거나_삭제된_글이면_404_POST_NOT_FOUND() throws Exception {
        expect404(summary(MISSING_ID));
    }

    // ---------- 인증 ----------

    @Test
    void 토큰이_없거나_틀리면_401() throws Exception {
        mvc.perform(get("/internal/v1/posts/" + postId + "/summary"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        mvc.perform(get("/internal/v1/posts/" + postId + "/chat-membership").param("userId", "" + authorId)
                        .header(InternalTokenFilter.HEADER, "wrong"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void 사용자_Access_토큰으로는_부를_수_없다() throws Exception {
        mvc.perform(get("/internal/v1/posts/" + postId + "/summary")
                        .header("Authorization", "Bearer " + tokenProvider.issueAccess(authorId).value()))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    /** 시작·마감·종료를 모두 과거로 옮긴다 (자동 종료 작업은 아직 돌지 않은 상태) */
    private void endInPast() {
        Instant past = Instant.now().minus(Duration.ofHours(1));
        sql("update posts set start_at = ?, end_at = ?, deadline_at = ? where id = ?",
                Timestamp.from(past.minus(Duration.ofHours(2))), Timestamp.from(past),
                Timestamp.from(past.minus(Duration.ofHours(2))), postId);
    }

    private long confirm(long user) {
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

    private ResultActions membership(long user) throws Exception {
        return membership(user, postId);
    }

    private ResultActions membership(long user, long post) throws Exception {
        return internal(get("/internal/v1/posts/" + post + "/chat-membership").param("userId", "" + user));
    }

    private ResultActions summary(long post) throws Exception {
        return internal(get("/internal/v1/posts/" + post + "/summary"));
    }

    private ResultActions internal(MockHttpServletRequestBuilder request)
            throws Exception {
        return mvc.perform(request.header(InternalTokenFilter.HEADER, TOKEN));
    }

    private static void expect404(ResultActions result) throws Exception {
        result.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("POST_NOT_FOUND"));
    }
}
