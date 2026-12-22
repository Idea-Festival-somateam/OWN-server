package com.example.own.post.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.global.config.ClockConfig;
import com.example.own.global.security.jwt.JwtTokenProvider;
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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** GET /v1/posts/following: 홈의 팔로잉 모집글 (PRD FR-HOME-03, BR-27, contracts/api/03-posts.md). */
@SpringBootTest
@Transactional
class PostFollowingControllerTest {

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PostRepository posts;

    @Autowired
    EntityManager em;

    @Autowired
    JwtTokenProvider tokenProvider;

    MockMvc mvc;
    long meId;
    long friendId;
    long strangerId;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        meId = UserRows.insert(jdbc, "me@example.com", "나");
        friendId = UserRows.insert(jdbc, "friend@example.com", "셔틀콕");
        strangerId = UserRows.insert(jdbc, "stranger@example.com", "모르는사람");
    }

    private static Instant kst(int daysAhead, int hour) {
        return ZonedDateTime.now(ClockConfig.SEOUL).plusDays(daysAhead).withHour(hour).withMinute(0).withSecond(0).withNano(0)
                .toInstant();
    }

    private long save(String title, long author, Instant createdAt) {
        Instant start = kst(3, 10);
        Post post = Post.create(author, title, Sport.BADMINTON, null, Region.BUK_GU, "장소", start, start.plus(Duration.ofHours(2)),
                null, 6, PostConditions.NONE, List.of(), "설명", createdAt);
        long id = posts.saveAndFlush(post).getId();
        em.clear();
        return id;
    }

    private long save(String title, long author) {
        return save(title, author, Instant.now());
    }

    private void sql(String sql, Object... args) {
        em.flush();
        jdbc.update(sql, args);
        em.clear();
    }

    private void follow(long follower, long followee) {
        sql("insert into follows (follower_id, followee_id, followed_at) values (?, ?, '2026-12-21 00:00:00')",
                follower, followee);
    }

    private ResultActions following(long user, String query) throws Exception {
        return mvc.perform(get("/v1/posts/following" + query).header("Authorization", bearer(user)));
    }

    private List<Long> pageIds(ResultActions result) throws Exception {
        String body = result.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<Number> ids = JsonPath.read(body, "$.content[*].postId");
        return ids.stream().map(Number::longValue).toList();
    }

    private String bearer(long userId) {
        return "Bearer " + tokenProvider.issueAccess(userId).value();
    }

    @Test
    void 내가_팔로우한_사람의_글만_준다() throws Exception {
        long friendPost = save("팔로우한 사람 글", friendId);
        save("모르는 사람 글", strangerId);
        save("내 글", meId);
        follow(meId, friendId);
        follow(strangerId, meId); // 나를 팔로우하는 사람의 글은 들어오지 않는다

        assertThat(pageIds(following(meId, ""))).containsExactly(friendPost);
    }

    @Test
    void 여러_사람의_글을_최신순으로_섞어서_준다() throws Exception {
        long other = UserRows.insert(jdbc, "other@example.com", "스매시");
        Instant base = Instant.now().minus(Duration.ofHours(5));
        long oldest = save("1", friendId, base);
        long newest = save("3", friendId, base.plus(Duration.ofHours(3)));
        long middle = save("2", other, base.plus(Duration.ofHours(1)));
        follow(meId, friendId);
        follow(meId, other);

        assertThat(pageIds(following(meId, ""))).containsExactly(newest, middle, oldest);
    }

    @Test
    void 모집_중인_글만_준다_모집_완료_취소_종료는_뺀다() throws Exception {
        long open = save("모집 중", friendId);
        long closed = save("모집 완료", friendId);
        long cancelled = save("모집 취소", friendId);
        long ended = save("종료", friendId);
        sql("update posts set status = 'CLOSED', closed_reason = 'CAPACITY' where id = ?", closed);
        sql("update posts set status = 'CANCELLED' where id = ?", cancelled);
        sql("update posts set status = 'ENDED' where id = ?", ended);
        follow(meId, friendId);

        assertThat(pageIds(following(meId, ""))).containsExactly(open);
    }

    @Test
    void 마감이나_종료_시간이_지났는데_아직_모집_중으로_저장된_글은_뺀다() throws Exception {
        long fresh = save("모집 중", friendId);
        long pastDeadline = save("마감 지남", friendId);
        long pastEnd = save("종료 지남", friendId);
        sql("update posts set deadline_at = ? where id = ?", Timestamp.from(Instant.now().minusSeconds(60)), pastDeadline);
        sql("update posts set start_at = ?, deadline_at = ?, end_at = ? where id = ?",
                Timestamp.from(Instant.now().minus(Duration.ofHours(3))),
                Timestamp.from(Instant.now().minus(Duration.ofHours(3))),
                Timestamp.from(Instant.now().minusSeconds(60)), pastEnd);
        follow(meId, friendId);

        assertThat(pageIds(following(meId, ""))).containsExactly(fresh);
    }

    @Test
    void 팔로우한_사람이_없으면_빈_페이지다() throws Exception {
        save("글", friendId);

        following(meId, "").andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(0)))
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.hasNext").value(false));
    }

    @Test
    void 팔로우한_사람의_모집_중인_글이_없으면_빈_페이지다() throws Exception {
        long cancelled = save("모집 취소", friendId);
        sql("update posts set status = 'CANCELLED' where id = ?", cancelled);
        follow(meId, friendId);

        following(meId, "").andExpect(status().isOk()).andExpect(jsonPath("$.content", hasSize(0)));
    }

    @Test
    void 팔로우를_취소하면_그_사람의_글이_빠진다() throws Exception {
        save("글", friendId);
        follow(meId, friendId);
        assertThat(pageIds(following(meId, ""))).hasSize(1);

        mvc.perform(delete("/v1/users/" + friendId + "/follow").header("Authorization", bearer(meId)))
                .andExpect(status().isOk());

        assertThat(pageIds(following(meId, ""))).isEmpty();
    }

    @Test
    void 차단하면_팔로우가_끊겨서_서로의_글이_빠진다() throws Exception {
        save("친구 글", friendId);
        long myPost = save("내 글", meId);
        follow(meId, friendId);
        follow(friendId, meId);

        // 상대가 나를 차단해도 양쪽 팔로우가 끊긴다 (BR-25)
        mvc.perform(post("/v1/blocks").header("Authorization", bearer(friendId))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"userId\":" + meId + "}"))
                .andExpect(status().isCreated());

        assertThat(pageIds(following(meId, ""))).isEmpty();
        assertThat(pageIds(following(friendId, ""))).doesNotContain(myPost).isEmpty();
    }

    @Test
    void 팔로우가_남아_있어도_차단_관계면_그_사람의_글을_뺀다() throws Exception {
        // 차단 뒤 팔로우 끊기가 실패한 상황. 어느 쪽이 차단했든 뺀다
        long other = UserRows.insert(jdbc, "other@example.com", "스매시");
        save("차단당한 사람 글", friendId);
        save("나를 차단한 사람 글", other);
        long strangerPost = save("상관없는 사람 글", strangerId);
        follow(meId, friendId);
        follow(meId, other);
        follow(meId, strangerId);
        sql("insert into blocks (blocker_id, blocked_id, blocked_at) values (?, ?, '2026-12-21 00:00:00')", meId, friendId);
        sql("insert into blocks (blocker_id, blocked_id, blocked_at) values (?, ?, '2026-12-21 00:00:00')", other, meId);

        following(meId, "").andExpect(jsonPath("$.totalElements").value(1));
        assertThat(pageIds(following(meId, ""))).containsExactly(strangerPost);
    }

    @Test
    void 작성_시간이_같으면_번호가_큰_글이_먼저다() throws Exception {
        Instant same = Instant.now().minus(Duration.ofHours(1));
        long first = save("먼저 저장", friendId, same);
        long second = save("나중 저장", friendId, same);
        follow(meId, friendId);

        assertThat(pageIds(following(meId, ""))).containsExactly(second, first);
    }

    @Test
    void 마지막_페이지를_넘으면_빈_배열이고_전체_수는_그대로다() throws Exception {
        save("글", friendId);
        follow(meId, friendId);

        following(meId, "?page=9").andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(0)))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.hasNext").value(false));
    }

    @Test
    void PostSummary_형식으로_준다() throws Exception {
        long id = save("주말 배드민턴", friendId);
        sql("update posts set confirmed_count = 3 where id = ?", id);
        follow(meId, friendId);

        following(meId, "").andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].postId").value(id))
                .andExpect(jsonPath("$.content[0].title").value("주말 배드민턴"))
                .andExpect(jsonPath("$.content[0].confirmedCount").value(3))
                .andExpect(jsonPath("$.content[0].capacity").value(6))
                .andExpect(jsonPath("$.content[0].status").value("OPEN"))
                .andExpect(jsonPath("$.content[0].author.userId").value(friendId))
                .andExpect(jsonPath("$.content[0].author.nickname").value("셔틀콕"))
                .andExpect(jsonPath("$.content[0].description").doesNotExist())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20));
    }

    @Test
    void 페이지네이션이_된다() throws Exception {
        Instant base = Instant.now().minus(Duration.ofHours(10));
        for (int i = 0; i < 5; i++) {
            save("글" + i, friendId, base.plus(Duration.ofMinutes(i)));
        }
        follow(meId, friendId);

        following(meId, "?page=0&size=2").andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.content[0].title").value("글4"))
                .andExpect(jsonPath("$.totalElements").value(5)).andExpect(jsonPath("$.totalPages").value(3))
                .andExpect(jsonPath("$.hasNext").value(true));
        following(meId, "?page=2&size=2").andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].title").value("글0"))
                .andExpect(jsonPath("$.hasNext").value(false));
    }

    @Test
    void 기본은_20개씩이다() throws Exception {
        for (int i = 0; i < 21; i++) {
            save("글" + i, friendId);
        }
        follow(meId, friendId);

        following(meId, "").andExpect(jsonPath("$.content", hasSize(20))).andExpect(jsonPath("$.hasNext").value(true));
        following(meId, "?size=50").andExpect(jsonPath("$.content", hasSize(21)));
    }

    @Test
    void 페이지_크기가_1에서_50_밖이거나_페이지가_음수면_400이다() throws Exception {
        for (String query : new String[] {"?size=0", "?size=51", "?page=-1", "?size=abc"}) {
            following(meId, query).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        }
    }

    @Test
    void 토큰이_없으면_401_UNAUTHORIZED() throws Exception {
        mvc.perform(get("/v1/posts/following"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void 쿼리에_다른_userId를_넣어도_토큰의_회원_기준이다() throws Exception {
        long friendPost = save("내가 팔로우한 사람 글", friendId);
        save("다른 사람이 팔로우한 글", strangerId);
        follow(meId, friendId);
        follow(friendId, strangerId);

        assertThat(pageIds(following(meId, "?userId=" + friendId))).containsExactly(friendPost);
    }
}
