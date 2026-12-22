package com.example.own.mypage.controller;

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
import com.example.own.post.service.PostStateTransition;
import com.example.own.support.UserRows;
import com.example.own.user.domain.Region;
import com.example.own.user.domain.Sport;
import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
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

/** GET /v1/me/activities (FR-MY-03). 기록은 모집·참가·취소·종료가 일어난 요청에서 쌓인다. */
@SpringBootTest
@Transactional
class ActivityControllerTest {

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PostRepository posts;

    @Autowired
    PostStateTransition transition;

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

    private long save(long author, int daysAhead) {
        Instant start = kst(daysAhead, 10);
        Post post = Post.create(author, "글" + daysAhead, Sport.BADMINTON, null, Region.BUK_GU, "장소", start,
                start.plus(Duration.ofHours(2)), null, 6, PostConditions.NONE, List.of(), "설명", Instant.now());
        long id = posts.saveAndFlush(post).getId();
        em.clear();
        return id;
    }

    private ResultActions send(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request,
                               long userId) throws Exception {
        return mvc.perform(request.header("Authorization", "Bearer " + tokenProvider.issueAccess(userId).value()));
    }

    private ResultActions activities(String query) throws Exception {
        return send(get("/v1/me/activities" + query), me);
    }

    private List<String> types() throws Exception {
        String body = activities("").andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.content[*].type");
    }

    private void join(long postId, long userId) throws Exception {
        send(post("/v1/posts/" + postId + "/participations"), userId).andExpect(status().is2xxSuccessful());
    }

    // --- 기록 쌓기 ---

    @Test
    void 모집글을_쓰면_POST_CREATED가_남는다() throws Exception {
        String json = """
                {"title":"주말 배드민턴","sport":"BADMINTON","sportOther":null,"region":"BUK_GU","place":"체육센터",
                 "startAt":"%s","endAt":"%s","deadlineAt":null,"capacity":6,"description":"설명"}
                """.formatted(kst(2, 10).atZone(ClockConfig.SEOUL).toOffsetDateTime(),
                kst(2, 12).atZone(ClockConfig.SEOUL).toOffsetDateTime());
        send(post("/v1/posts").contentType(MediaType.APPLICATION_JSON).content(json), me)
                .andExpect(status().isCreated());

        activities("").andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].type").value("POST_CREATED"))
                .andExpect(jsonPath("$.content[0].post.title").value("주말 배드민턴"))
                .andExpect(jsonPath("$.content[0].activityId").isNumber())
                .andExpect(jsonPath("$.content[0].occurredAt").isString())
                .andExpect(jsonPath("$.hasNext").value(false))
                .andExpect(jsonPath("$.nextCursor").doesNotExist());
    }

    @Test
    void 참가하면_JOINED가_남고_취소하면_PARTICIPATION_CANCELLED가_남는다() throws Exception {
        long postId = save(other, 3);
        join(postId, me);
        send(delete("/v1/posts/" + postId + "/participations/me"), me).andExpect(status().isOk());

        assertThat(types()).containsExactly("PARTICIPATION_CANCELLED", "JOINED");
        activities("").andExpect(jsonPath("$.content[0].post.postId").value(postId))
                .andExpect(jsonPath("$.content[0].post.startAt").isString());
    }

    @Test
    void 이미_참가한_모임에_다시_신청해도_JOINED는_한_번만_남는다() throws Exception {
        long postId = save(other, 3);
        join(postId, me);
        join(postId, me);

        assertThat(types()).containsExactly("JOINED");
    }

    @Test
    void 이미_취소한_참가를_다시_취소해도_내역은_한_번만_남는다() throws Exception {
        long postId = save(other, 3);
        join(postId, me);
        send(delete("/v1/posts/" + postId + "/participations/me"), me).andExpect(status().isOk());
        send(delete("/v1/posts/" + postId + "/participations/me"), me).andExpect(status().isOk());

        assertThat(types()).containsExactly("PARTICIPATION_CANCELLED", "JOINED");
    }

    @Test
    void 참가자가_있는_글을_취소하면_작성자에게_POST_CANCELLED가_남는다() throws Exception {
        long postId = save(me, 3);
        join(postId, other);
        send(post("/v1/posts/" + postId + "/cancel").contentType(MediaType.APPLICATION_JSON).content("{}"), me)
                .andExpect(status().isOk());

        assertThat(types()).containsExactly("POST_CANCELLED");
    }

    @Test
    void 모임이_끝나면_작성자와_확정_참가자_모두에게_ENDED가_남는다() throws Exception {
        long postId = save(me, 3);
        join(postId, other);
        long third = UserRows.insert(jdbc, "third@example.com", "셋째");
        join(postId, third);
        send(delete("/v1/posts/" + postId + "/participations/me"), third).andExpect(status().isOk());

        // 종료 시간이 지난 뒤 자동 종료가 돈다
        Instant after = kst(3, 10).plus(Duration.ofHours(3));
        transition.apply(postId, after);
        em.flush();

        assertThat(types()).containsExactly("ENDED");
        String body = send(get("/v1/me/activities"), other).andReturn().getResponse().getContentAsString();
        assertThat((List<String>) JsonPath.read(body, "$.content[*].type")).containsExactly("ENDED", "JOINED");
        // 취소한 사람에게는 ENDED가 남지 않는다
        String thirdBody = send(get("/v1/me/activities"), third).andReturn().getResponse().getContentAsString();
        assertThat((List<String>) JsonPath.read(thirdBody, "$.content[*].type"))
                .containsExactly("PARTICIPATION_CANCELLED", "JOINED");
    }

    @Test
    void 자동_종료가_두_번_돌아도_ENDED는_한_번만_남는다() throws Exception {
        long postId = save(me, 3);
        Instant after = kst(3, 10).plus(Duration.ofHours(3));
        transition.apply(postId, after);
        transition.apply(postId, after.plusSeconds(60));
        em.flush();

        assertThat(types()).containsExactly("ENDED");
    }

    @Test
    void 글을_삭제하면_그_글의_내역은_남지_않는다() throws Exception {
        long postId = save(me, 3);
        jdbc.update("insert into activities (user_id, type, post_id, occurred_at) values (?, 'POST_CREATED', ?, now())",
                me, postId);
        em.clear();
        assertThat(types()).containsExactly("POST_CREATED");

        send(delete("/v1/posts/" + postId), me).andExpect(status().isNoContent());

        assertThat(types()).isEmpty();
        assertThat(jdbc.queryForObject("select count(*) from activities where post_id = ?", Integer.class, postId))
                .isZero();
    }

    @Test
    void 삭제를_거절당한_글의_내역은_그대로다() throws Exception {
        long postId = save(me, 3);
        join(postId, other);
        send(delete("/v1/posts/" + postId), me).andExpect(status().isConflict());

        send(get("/v1/me/activities"), other).andExpect(jsonPath("$.content", hasSize(1)));
    }

    // --- 목록 ---

    @Test
    void 내_내역만_최신순으로_준다() throws Exception {
        long a = save(other, 2);
        long b = save(other, 3);
        join(a, me);
        join(b, me);
        join(a, UserRows.insert(jdbc, "third.com", "셋째")); // 다른 사람의 참가는 내 내역에 없다

        activities("").andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.content[0].post.postId").value(b))
                .andExpect(jsonPath("$.content[1].post.postId").value(a));
    }

    @Test
    void 커서로_다음_페이지를_이어_받는다() throws Exception {
        for (int day = 2; day <= 6; day++) {
            join(save(other, day), me);
        }

        String first = activities("?size=2").andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.hasNext").value(true)).andReturn().getResponse().getContentAsString();
        String cursor = JsonPath.read(first, "$.nextCursor");
        String second = activities("?size=2&cursor=" + cursor).andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.hasNext").value(true)).andReturn().getResponse().getContentAsString();
        String last = activities("?size=2&cursor=" + (String) JsonPath.read(second, "$.nextCursor"))
                .andExpect(jsonPath("$.content", hasSize(1))).andExpect(jsonPath("$.hasNext").value(false))
                .andExpect(jsonPath("$.nextCursor").doesNotExist()).andReturn().getResponse().getContentAsString();

        List<Number> ids = new java.util.ArrayList<>();
        for (String page : List.of(first, second, last)) {
            ids.addAll(JsonPath.<List<Number>>read(page, "$.content[*].activityId"));
        }
        assertThat(ids).hasSize(5).doesNotHaveDuplicates().isSortedAccordingTo((x, y) -> Long.compare(y.longValue(), x.longValue()));
    }

    @Test
    void 내역이_없으면_200과_빈_배열이다() throws Exception {
        activities("").andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(0)))
                .andExpect(jsonPath("$.hasNext").value(false));
    }

    @Test
    void 서버가_만들지_않은_cursor와_범위를_벗어난_size는_400_INVALID_REQUEST() throws Exception {
        activities("?cursor=abc").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        activities("?size=0").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        activities("?size=51").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    void 토큰이_없으면_401_UNAUTHORIZED() throws Exception {
        mvc.perform(get("/v1/me/activities")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }
}
