package com.example.own.mypage.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.global.config.ClockConfig;
import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.participation.domain.Participation;
import com.example.own.participation.repository.ParticipationRepository;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostConditions;
import com.example.own.post.repository.PostRepository;
import com.example.own.support.UserRows;
import com.example.own.user.domain.Region;
import com.example.own.user.domain.Sport;
import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** GET /v1/me/posts (FR-MY-01)와 GET /v1/me/participations (FR-MY-02). */
@SpringBootTest
@Transactional
class MyPageControllerTest {

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PostRepository posts;

    @Autowired
    ParticipationRepository participations;

    @Autowired
    EntityManager em;

    @Autowired
    JwtTokenProvider tokenProvider;

    MockMvc mvc;
    long me;
    long other;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        me = UserRows.insert(jdbc, "me@example.com", "나");
        other = UserRows.insert(jdbc, "other@example.com", "다른사람");
    }

    private static Instant kst(int daysAhead, int hour) {
        return ZonedDateTime.now(ClockConfig.SEOUL).plusDays(daysAhead).withHour(hour).withMinute(0).withSecond(0)
                .withNano(0).toInstant();
    }

    private long save(long author, Instant start) {
        Post post = Post.create(author, "글", Sport.BADMINTON, null, Region.BUK_GU, "장소", start,
                start.plus(Duration.ofHours(2)), null, 6, PostConditions.NONE, List.of(), "설명", Instant.now());
        long id = posts.saveAndFlush(post).getId();
        em.clear();
        return id;
    }

    private long save(long author, int daysAhead) {
        return save(author, kst(daysAhead, 10));
    }

    private void sql(String sql, Object... args) {
        em.flush();
        jdbc.update(sql, args);
        em.clear();
    }

    private void setStatus(long postId, String status) {
        sql("update posts set status = ? where id = ?", status, postId);
    }

    /** 이미 끝난 모임으로 만든다 (종료 시간이 한 시간 전) */
    private void setOver(long postId) {
        sql("update posts set start_at = ?, end_at = ?, deadline_at = ? where id = ?",
                Timestamp.from(Instant.now().minus(Duration.ofHours(4))), Timestamp.from(Instant.now().minus(Duration.ofHours(1))),
                Timestamp.from(Instant.now().minus(Duration.ofHours(5))), postId);
    }

    private long join(long postId, long userId) {
        return participations.saveAndFlush(Participation.confirm(postId, userId, Instant.now())).getId();
    }

    private long joinAndCancel(long postId, long userId) {
        Participation participation = Participation.confirm(postId, userId, Instant.now());
        participation.cancel(Instant.now());
        return participations.saveAndFlush(participation).getId();
    }

    private ResultActions getAs(String path, long userId) throws Exception {
        return mvc.perform(get(path).header("Authorization", "Bearer " + tokenProvider.issueAccess(userId).value()));
    }

    private List<Long> postIds(String path) throws Exception {
        String body = getAs(path, me).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<Number> ids = JsonPath.read(body, "$.content[*].postId");
        return ids.stream().map(Number::longValue).toList();
    }

    private List<Long> participationPostIds(String query) throws Exception {
        String body = getAs("/v1/me/participations" + query, me).andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString();
        List<Number> ids = JsonPath.read(body, "$.content[*].post.postId");
        return ids.stream().map(Number::longValue).toList();
    }

    // --- 내 모집글 ---

    @Test
    void 내가_쓴_글만_시작이_늦은_순으로_준다() throws Exception {
        long soon = save(me, 2);
        long late = save(me, 9);
        save(other, 3);

        assertThat(postIds("/v1/me/posts")).containsExactly(late, soon);
    }

    @Test
    void status를_생략하면_모집_취소까지_전부_준다() throws Exception {
        long open = save(me, 2);
        long closed = save(me, 3);
        long cancelled = save(me, 4);
        long ended = save(me, 5);
        setStatus(closed, "CLOSED");
        setStatus(cancelled, "CANCELLED");
        setStatus(ended, "ENDED");

        assertThat(postIds("/v1/me/posts")).containsExactly(ended, cancelled, closed, open);
    }

    @Test
    void status로_걸러_준다() throws Exception {
        long open = save(me, 2);
        long closed = save(me, 3);
        long cancelled = save(me, 4);
        long ended = save(me, 5);
        setStatus(closed, "CLOSED");
        setStatus(cancelled, "CANCELLED");
        setStatus(ended, "ENDED");

        assertThat(postIds("/v1/me/posts?status=OPEN")).containsExactly(open);
        assertThat(postIds("/v1/me/posts?status=CLOSED")).containsExactly(closed);
        assertThat(postIds("/v1/me/posts?status=CANCELLED")).containsExactly(cancelled);
        assertThat(postIds("/v1/me/posts?status=ENDED")).containsExactly(ended);
    }

    @Test
    void status는_저장된_값이_아니라_서버_시간_기준이다() throws Exception {
        long over = save(me, 2);
        setOver(over); // 저장된 상태는 아직 OPEN이지만 종료 시간이 지났다

        assertThat(postIds("/v1/me/posts?status=OPEN")).isEmpty();
        assertThat(postIds("/v1/me/posts?status=ENDED")).containsExactly(over);
    }

    @Test
    void 글이_없으면_200과_빈_배열이다() throws Exception {
        getAs("/v1/me/posts", me).andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(0)))
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.hasNext").value(false));
    }

    @Test
    void 글은_PostSummary_전체로_나간다() throws Exception {
        long id = save(me, 2);

        getAs("/v1/me/posts", me).andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].postId").value(id))
                .andExpect(jsonPath("$.content[0].title").value("글"))
                .andExpect(jsonPath("$.content[0].status").value("OPEN"))
                .andExpect(jsonPath("$.content[0].author.userId").value(me));
    }

    @Test
    void 글_목록도_페이지로_나눈다() throws Exception {
        long a = save(me, 2);
        long b = save(me, 3);
        long c = save(me, 4);

        assertThat(postIds("/v1/me/posts?size=2&page=0")).containsExactly(c, b);
        assertThat(postIds("/v1/me/posts?size=2&page=1")).containsExactly(a);
        getAs("/v1/me/posts?size=2&page=1", me).andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2)).andExpect(jsonPath("$.hasNext").value(false));
    }

    @Test
    void 잘못된_status나_페이지는_400_INVALID_REQUEST() throws Exception {
        getAs("/v1/me/posts?status=ALL", me).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        getAs("/v1/me/posts?page=-1", me).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        getAs("/v1/me/posts?size=0", me).andExpect(status().isBadRequest());
        getAs("/v1/me/posts?size=51", me).andExpect(status().isBadRequest());
    }

    // --- 내 참가 모임 ---

    @Test
    void 기본은_UPCOMING이고_확정이고_끝나지_않은_모임을_시작이_가까운_순으로_준다() throws Exception {
        long late = save(other, 9);
        long soon = save(other, 2);
        long notJoined = save(other, 5);
        join(late, me);
        join(soon, me);

        assertThat(participationPostIds("")).containsExactly(soon, late);
        assertThat(participationPostIds("?scope=UPCOMING")).containsExactly(soon, late);
        assertThat(notJoined).isNotIn(participationPostIds(""));
    }

    @Test
    void 응답에_참가_정보와_PostSummary가_나가고_chatRoomId는_null이다() throws Exception {
        long postId = save(other, 2);
        long participationId = join(postId, me);

        getAs("/v1/me/participations", me).andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].participationId").value(participationId))
                .andExpect(jsonPath("$.content[0].status").value("CONFIRMED"))
                .andExpect(jsonPath("$.content[0].post.postId").value(postId))
                .andExpect(jsonPath("$.content[0].post.place").value("장소"))
                .andExpect(jsonPath("$.content[0].chatRoomId").doesNotExist())
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void 내가_쓴_글은_참가_모임이_아니다() throws Exception {
        save(me, 2);

        assertThat(participationPostIds("")).isEmpty();
    }

    @Test
    void 종료_시간이_지난_모임은_PAST로_간다() throws Exception {
        long upcoming = save(other, 2);
        long pastByTime = save(other, 3);   // 저장된 상태는 OPEN이지만 종료 시간이 지났다
        long pastByStatus = save(other, 4);
        join(upcoming, me);
        join(pastByTime, me);
        join(pastByStatus, me);
        setOver(pastByTime);
        setStatus(pastByStatus, "ENDED");

        assertThat(participationPostIds("?scope=UPCOMING")).containsExactly(upcoming);
        assertThat(participationPostIds("?scope=PAST")).containsExactlyInAnyOrder(pastByTime, pastByStatus);
    }

    @Test
    void PAST는_시작이_늦은_순이다() throws Exception {
        long first = save(other, 2);
        long second = save(other, 3);
        join(first, me);
        join(second, me);
        setStatus(first, "ENDED");
        setStatus(second, "ENDED");

        assertThat(participationPostIds("?scope=PAST")).containsExactly(second, first);
    }

    @Test
    void 내가_취소한_모임과_모집이_취소된_모임은_CANCELLED로_간다() throws Exception {
        long mine = save(other, 2);
        long postCancelled = save(other, 3);
        long active = save(other, 4);
        joinAndCancel(mine, me);
        join(postCancelled, me);
        setStatus(postCancelled, "CANCELLED");
        join(active, me);

        assertThat(participationPostIds("?scope=CANCELLED")).containsExactly(postCancelled, mine);
        assertThat(participationPostIds("?scope=UPCOMING")).containsExactly(active);
    }

    @Test
    void 모집이_취소된_모임은_UPCOMING과_PAST에서_빠진다() throws Exception {
        long postId = save(other, 2);
        join(postId, me);
        setStatus(postId, "CANCELLED");

        assertThat(participationPostIds("?scope=UPCOMING")).isEmpty();
        assertThat(participationPostIds("?scope=PAST")).isEmpty();
        assertThat(participationPostIds("?scope=CANCELLED")).containsExactly(postId);
    }

    @Test
    void 취소한_모임을_다시_신청해_확정이면_UPCOMING에만_나온다() throws Exception {
        long postId = save(other, 2);
        joinAndCancel(postId, me);
        join(postId, me);

        assertThat(participationPostIds("?scope=UPCOMING")).containsExactly(postId);
        assertThat(participationPostIds("?scope=CANCELLED")).isEmpty();
    }

    @Test
    void 여러_번_취소해도_모임당_한_건만_나오고_상태는_CANCELLED다() throws Exception {
        long postId = save(other, 2);
        joinAndCancel(postId, me);
        long lastCancel = joinAndCancel(postId, me);

        getAs("/v1/me/participations?scope=CANCELLED", me).andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].participationId").value(lastCancel))
                .andExpect(jsonPath("$.content[0].status").value("CANCELLED"))
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void 다른_사람의_참가는_보이지_않는다() throws Exception {
        long postId = save(other, 2);
        long third = UserRows.insert(jdbc, "third@example.com", "세번째");
        join(postId, third);
        joinAndCancel(save(other, 3), third);

        assertThat(participationPostIds("")).isEmpty();
        assertThat(participationPostIds("?scope=CANCELLED")).isEmpty();
    }

    @Test
    void 참가_모임도_페이지로_나눈다() throws Exception {
        long a = save(other, 2);
        long b = save(other, 3);
        long c = save(other, 4);
        join(a, me);
        join(b, me);
        join(c, me);

        assertThat(participationPostIds("?size=2&page=0")).containsExactly(a, b);
        assertThat(participationPostIds("?size=2&page=1")).containsExactly(c);
        getAs("/v1/me/participations?size=2", me).andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2)).andExpect(jsonPath("$.hasNext").value(true));
    }

    @Test
    void 참가한_모임이_없으면_200과_빈_배열이다() throws Exception {
        getAs("/v1/me/participations", me).andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(0)))
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void 잘못된_scope나_페이지는_400_INVALID_REQUEST() throws Exception {
        getAs("/v1/me/participations?scope=ALL", me).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        getAs("/v1/me/participations?page=-1", me).andExpect(status().isBadRequest());
        getAs("/v1/me/participations?size=51", me).andExpect(status().isBadRequest());
    }

    // --- 권한 ---

    @Test
    void 토큰이_없으면_401_UNAUTHORIZED() throws Exception {
        mvc.perform(get("/v1/me/posts")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        mvc.perform(get("/v1/me/participations")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }
}
