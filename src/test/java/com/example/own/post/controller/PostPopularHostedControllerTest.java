package com.example.own.post.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.global.config.ClockConfig;
import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostConditions;
import com.example.own.post.repository.PostRepository;
import com.example.own.support.GwangjuRegions;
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

/** GET /v1/posts/popular (BR-24a)와 GET /v1/users/{userId}/hosted-posts (BR-28). */
@SpringBootTest
@Transactional
class PostPopularHostedControllerTest {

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

    MockMvc mvc;
    long authorId;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        authorId = UserRows.insert(jdbc, "셔틀콕");
    }

    private static Instant kst(int daysAhead, int hour) {
        return ZonedDateTime.now(ClockConfig.SEOUL).plusDays(daysAhead).withHour(hour).withMinute(0).withSecond(0).withNano(0)
                .toInstant();
    }

    /** 사흘 뒤 시작이 기본이다. confirmed는 작성자를 포함한 확정 인원이다. */
    private long save(String title, long author, int capacity, int confirmed, Instant start) {
        return save(title, author, capacity, confirmed, start, GwangjuRegions.BUK_GU);
    }

    private long save(String title, long author, int capacity, int confirmed, Instant start, Region region) {
        Post post = Post.create(author, title, Sport.BADMINTON, null, region, "장소", start, start.plus(Duration.ofHours(2)),
                null, capacity, PostConditions.NONE, List.of(), "설명", Instant.now());
        long id = posts.saveAndFlush(post).getId();
        em.flush();
        jdbc.update("update posts set confirmed_count = ? where id = ?", confirmed, id);
        em.clear();
        return id;
    }

    private void sql(String sql, Object... args) {
        em.flush();
        jdbc.update(sql, args);
        em.clear();
    }

    private List<Long> arrayIds(ResultActions result) throws Exception {
        String body = result.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<Number> ids = JsonPath.read(body, "$[*].postId");
        return ids.stream().map(Number::longValue).toList();
    }

    private List<Long> pageIds(ResultActions result) throws Exception {
        String body = result.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<Number> ids = JsonPath.read(body, "$.content[*].postId");
        return ids.stream().map(Number::longValue).toList();
    }

    private ResultActions popular(String query) throws Exception {
        return mvc.perform(get("/v1/posts/popular" + query));
    }

    private String bearer(long userId) {
        return "Bearer " + tokenProvider.issueAccess(userId).value();
    }

    private void block(long blocker, long blocked) {
        sql("insert into blocks (blocker_id, blocked_id, blocked_at) values (?, ?, '2026-12-21 00:00:00')", blocker, blocked);
    }

    private ResultActions hostedAs(long viewerId, long userId, String query) throws Exception {
        return mvc.perform(get("/v1/users/" + userId + "/hosted-posts" + query).header("Authorization", bearer(viewerId)));
    }

    private ResultActions hosted(long userId, String query) throws Exception {
        return mvc.perform(get("/v1/users/" + userId + "/hosted-posts" + query));
    }

    // --- 인기 모집글 ---

    @Test
    void 확정_인원_정원_비율이_높은_순으로_준다() throws Exception {
        long low = save("1/6", authorId, 6, 1, kst(3, 10));      // 0.17
        long high = save("5/6", authorId, 6, 5, kst(3, 10));     // 0.83
        long middle = save("3/6", authorId, 6, 3, kst(3, 10));   // 0.50
        long almost = save("9/10", authorId, 10, 9, kst(3, 10)); // 0.90

        assertThat(arrayIds(popular(""))).containsExactly(almost, high, middle, low);
    }

    @Test
    void 비율은_인원수가_아니라_비율로_비교한다() throws Exception {
        long smallFull = save("2/4", authorId, 4, 2, kst(3, 10));     // 0.50
        long bigHigher = save("30/50", authorId, 50, 30, kst(3, 10)); // 0.60
        long bigLower = save("20/50", authorId, 50, 20, kst(3, 10));  // 0.40

        assertThat(arrayIds(popular(""))).containsExactly(bigHigher, smallFull, bigLower);
    }

    @Test
    void 비율이_같으면_일정이_가까운_글이_먼저다() throws Exception {
        long late = save("늦은 일정", authorId, 6, 3, kst(6, 10));
        long soon = save("빠른 일정", authorId, 6, 3, kst(2, 10));
        long middle = save("중간 일정", authorId, 4, 2, kst(4, 10)); // 2/4 = 3/6

        assertThat(arrayIds(popular(""))).containsExactly(soon, middle, late);
    }

    @Test
    void 비율과_일정이_모두_같으면_번호가_작은_글이_먼저다() throws Exception {
        Instant start = kst(3, 10);
        long first = save("먼저", authorId, 6, 3, start);
        long second = save("나중", authorId, 6, 3, start);

        assertThat(arrayIds(popular(""))).containsExactly(first, second);
    }

    @Test
    void 모집_중인_글만_준다_모집_완료_취소_종료는_뺀다() throws Exception {
        long open = save("모집 중", authorId, 6, 4, kst(3, 10));
        long closed = save("모집 완료", authorId, 6, 6, kst(3, 10));
        long cancelled = save("모집 취소", authorId, 6, 5, kst(3, 10));
        long ended = save("종료", authorId, 6, 5, kst(3, 10));
        sql("update posts set status = 'CLOSED', closed_reason = 'CAPACITY' where id = ?", closed);
        sql("update posts set status = 'CANCELLED' where id = ?", cancelled);
        sql("update posts set status = 'ENDED' where id = ?", ended);

        assertThat(arrayIds(popular(""))).containsExactly(open);
    }

    @Test
    void 마감이_지났는데_아직_모집_중으로_저장된_글은_인기_글에서_뺀다() throws Exception {
        long stale = save("자동 마감 전", authorId, 6, 5, kst(3, 10));
        long fresh = save("모집 중", authorId, 6, 2, kst(3, 10));
        sql("update posts set deadline_at = ? where id = ?", Timestamp.from(Instant.now().minusSeconds(60)), stale);

        assertThat(arrayIds(popular(""))).containsExactly(fresh);
    }

    @Test
    void 기본_10개이고_size로_개수를_정한다() throws Exception {
        for (int i = 0; i < 12; i++) {
            save("글" + i, authorId, 20, 1 + i, kst(3, 10));
        }

        assertThat(arrayIds(popular(""))).hasSize(10);
        assertThat(arrayIds(popular("?size=3"))).hasSize(3);
        assertThat(arrayIds(popular("?size=50"))).hasSize(12);
    }

    @Test
    void size가_1에서_50_밖이거나_숫자가_아니면_400이다() throws Exception {
        for (String query : new String[] {"?size=0", "?size=-1", "?size=51", "?size=many"}) {
            popular(query).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        }
    }

    @Test
    void 모집_중인_글이_없으면_빈_배열이다() throws Exception {
        popular("").andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void 인기_글은_PostSummary_형식이고_로그인_없이_볼_수_있다() throws Exception {
        long id = save("인기", authorId, 6, 3, kst(3, 10));

        popular("").andExpect(status().isOk())
                .andExpect(jsonPath("$[0].postId").value(id))
                .andExpect(jsonPath("$[0].confirmedCount").value(3))
                .andExpect(jsonPath("$[0].capacity").value(6))
                .andExpect(jsonPath("$[0].status").value("OPEN"))
                .andExpect(jsonPath("$[0].author.nickname").value("셔틀콕"))
                .andExpect(jsonPath("$[0].description").doesNotExist());
    }

    @Test
    void 인기_글에서_잘못된_토큰이면_401이다() throws Exception {
        mvc.perform(get("/v1/posts/popular").header("Authorization", "Bearer not-a-token"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void popular라는_경로는_글_번호로_해석되지_않는다() throws Exception {
        save("글", authorId, 6, 3, kst(3, 10));

        popular("").andExpect(status().isOk()).andExpect(jsonPath("$[0].title").value("글"));
    }

    @Test
    void 인기_글에서도_차단_관계인_사람의_글은_어느_쪽이_차단했든_빼고_개수를_채운다() throws Exception {
        long me = UserRows.insert(jdbc, "나");
        long blockedByMe = UserRows.insert(jdbc, "차단한사람");
        long blockedMe = UserRows.insert(jdbc, "나를차단");
        long hidden1 = save("내가 차단한 사람 글", blockedByMe, 6, 5, kst(3, 10));
        long hidden2 = save("나를 차단한 사람 글", blockedMe, 6, 4, kst(3, 10));
        long first = save("보이는 글 1", authorId, 6, 3, kst(3, 10));
        long second = save("보이는 글 2", authorId, 6, 2, kst(3, 10));
        block(me, blockedByMe);
        block(blockedMe, me);

        assertThat(arrayIds(mvc.perform(get("/v1/posts/popular?size=2")
                .header("Authorization", bearer(me))))).containsExactly(first, second);
        // 로그인하지 않았으면 그대로 다 나온다
        assertThat(arrayIds(popular(""))).containsExactly(hidden1, hidden2, first, second);
    }

    @Test
    void 회원은_활동_지역의_글_중에서_인기_글을_받는다() throws Exception {
        long me = UserRows.insert(jdbc, "나");
        UserRows.insertRegions(jdbc, me, GwangjuRegions.BUK_GU, Region.of("11680"));
        long gangnam = save("강남 글", authorId, 6, 3, kst(3, 10), Region.of("11680"));
        long seoulOther = save("서초 글", authorId, 6, 6, kst(3, 10), Region.of("11650"));
        long buk = save("북구 글", authorId, 6, 4, kst(3, 10), GwangjuRegions.BUK_GU);
        long busanBuk = save("부산 북구 글", authorId, 6, 5, kst(3, 10), Region.of("26320"));

        assertThat(arrayIds(mvc.perform(get("/v1/posts/popular").header("Authorization", bearer(me)))))
                .containsExactly(buk, gangnam);
        // 비회원은 전국 글에서 고른다
        assertThat(arrayIds(popular(""))).containsExactly(seoulOther, busanBuk, buk, gangnam);
    }

    @Test
    void 활동_지역이_없는_회원은_전국_글에서_인기_글을_받는다() throws Exception {
        long me = UserRows.insert(jdbc, "나");
        long seoul = save("서울 글", authorId, 6, 5, kst(3, 10), Region.of("11680"));
        long buk = save("북구 글", authorId, 6, 3, kst(3, 10), GwangjuRegions.BUK_GU);

        assertThat(arrayIds(mvc.perform(get("/v1/posts/popular").header("Authorization", bearer(me)))))
                .containsExactly(seoul, buk);
    }

    @Test
    void 활동_지역에_모집_중인_글이_없으면_다른_지역_글로_채우지_않고_빈_배열이다() throws Exception {
        long me = UserRows.insert(jdbc, "나");
        UserRows.insertRegions(jdbc, me, Region.of("50110"));
        save("북구 글", authorId, 6, 3, kst(3, 10), GwangjuRegions.BUK_GU);

        mvc.perform(get("/v1/posts/popular").header("Authorization", bearer(me)))
                .andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void 토큰의_회원이_DB에_없어도_인기_글은_전국_글로_준다() throws Exception {
        long seoul = save("서울 글", authorId, 6, 5, kst(3, 10), Region.of("11680"));
        long buk = save("북구 글", authorId, 6, 3, kst(3, 10), GwangjuRegions.BUK_GU);

        assertThat(arrayIds(mvc.perform(get("/v1/posts/popular").header("Authorization", bearer(999_999L)))))
                .containsExactly(seoul, buk);
    }

    @Test
    void 한도가_3개로_줄기_전에_활동_지역을_5개_고른_회원도_5개_지역의_인기_글을_받는다() throws Exception {
        long me = UserRows.insert(jdbc, "나");
        UserRows.insertRegions(jdbc, me, GwangjuRegions.DONG_GU, GwangjuRegions.SEO_GU, GwangjuRegions.NAM_GU,
                GwangjuRegions.BUK_GU, GwangjuRegions.GWANGSAN_GU);
        long gwangsan = save("광산구 글", authorId, 6, 5, kst(3, 10), GwangjuRegions.GWANGSAN_GU);
        long dong = save("동구 글", authorId, 6, 3, kst(3, 10), GwangjuRegions.DONG_GU);
        save("서울 글", authorId, 6, 6, kst(3, 10), Region.of("11680"));

        assertThat(arrayIds(mvc.perform(get("/v1/posts/popular").header("Authorization", bearer(me)))))
                .containsExactly(gwangsan, dong);
    }

    // --- 주최 모임 ---

    @Test
    void 그_사람이_만든_모집_중_모집_완료_종료_글만_준다_모집_취소는_뺀다() throws Exception {
        long open = save("모집 중", authorId, 6, 1, kst(3, 10));
        long closed = save("모집 완료", authorId, 6, 6, kst(4, 10));
        long ended = save("종료", authorId, 6, 3, kst(5, 10));
        long cancelled = save("모집 취소", authorId, 6, 3, kst(6, 10));
        sql("update posts set status = 'CLOSED', closed_reason = 'CAPACITY' where id = ?", closed);
        sql("update posts set status = 'ENDED' where id = ?", ended);
        sql("update posts set status = 'CANCELLED' where id = ?", cancelled);

        assertThat(pageIds(hosted(authorId, ""))).containsExactlyInAnyOrder(open, closed, ended).doesNotContain(cancelled);
    }

    @Test
    void 시작_시간이_늦은_순으로_준다() throws Exception {
        long soon = save("빠른", authorId, 6, 1, kst(2, 10));
        long late = save("늦은", authorId, 6, 1, kst(8, 10));
        long middle = save("중간", authorId, 6, 1, kst(5, 10));

        assertThat(pageIds(hosted(authorId, ""))).containsExactly(late, middle, soon);
    }

    @Test
    void 이미_끝난_모임도_시작_시간이_늦은_순으로_섞여_나온다() throws Exception {
        long upcoming = save("앞으로", authorId, 6, 1, kst(3, 10));
        long past = save("지난", authorId, 6, 3, kst(1, 10));
        sql("update posts set start_at = ?, end_at = ?, deadline_at = ? where id = ?", Timestamp.from(Instant.now().minus(Duration.ofDays(2))),
                Timestamp.from(Instant.now().minus(Duration.ofDays(2)).plusSeconds(7200)), Timestamp.from(Instant.now().minus(Duration.ofDays(2))), past);

        hosted(authorId, "").andExpect(jsonPath("$.content[0].postId").value(upcoming))
                .andExpect(jsonPath("$.content[1].postId").value(past))
                .andExpect(jsonPath("$.content[1].status").value("ENDED"));
    }

    @Test
    void 다른_사람의_글은_섞이지_않는다() throws Exception {
        long other = UserRows.insert(jdbc, "스매시");
        long mine = save("내 글", authorId, 6, 1, kst(3, 10));
        long theirs = save("남의 글", other, 6, 1, kst(3, 10));

        assertThat(pageIds(hosted(authorId, ""))).containsExactly(mine);
        assertThat(pageIds(hosted(other, ""))).containsExactly(theirs);
    }

    @Test
    void 주최한_모임이_없으면_빈_페이지이고_오류가_아니다() throws Exception {
        hosted(authorId, "").andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(0)))
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.hasNext").value(false));
    }

    @Test
    void 페이지네이션이_된다() throws Exception {
        for (int i = 0; i < 5; i++) {
            save("글" + i, authorId, 6, 1, kst(2 + i, 10));
        }

        hosted(authorId, "?page=0&size=2").andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.totalElements").value(5)).andExpect(jsonPath("$.totalPages").value(3))
                .andExpect(jsonPath("$.hasNext").value(true));
        hosted(authorId, "?page=2&size=2").andExpect(jsonPath("$.content", hasSize(1))).andExpect(jsonPath("$.hasNext").value(false));
    }

    @Test
    void 없는_사용자면_404_USER_NOT_FOUND() throws Exception {
        hosted(authorId + 9999, "").andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
    }

    @Test
    void 페이지_크기가_1에서_50_밖이거나_페이지가_음수면_400이다() throws Exception {
        for (String query : new String[] {"?size=0", "?size=51", "?page=-1", "?size=abc"}) {
            hosted(authorId, query).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        }
    }

    @Test
    void 사용자_번호가_숫자가_아니면_400이다() throws Exception {
        mvc.perform(get("/v1/users/abc/hosted-posts")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    void 로그인_없이_볼_수_있고_잘못된_토큰이면_401이다() throws Exception {
        save("글", authorId, 6, 1, kst(3, 10));

        hosted(authorId, "").andExpect(status().isOk()).andExpect(jsonPath("$.content[0].author.nickname").value("셔틀콕"));
        mvc.perform(get("/v1/users/" + authorId + "/hosted-posts").header("Authorization", "Bearer bad"))
                .andExpect(status().isUnauthorized());
    }

    // --- 주최 모임과 차단 (BR-25) ---

    private void assertEmptyPage(ResultActions result) throws Exception {
        result.andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(0)))
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.totalPages").value(0))
                .andExpect(jsonPath("$.hasNext").value(false));
    }

    @Test
    void 내가_차단한_사람의_주최_모임은_빈_목록이다() throws Exception {
        long me = UserRows.insert(jdbc, "나");
        save("글 1", authorId, 6, 1, kst(3, 10));
        save("글 2", authorId, 6, 1, kst(4, 10));
        block(me, authorId);

        assertEmptyPage(hostedAs(me, authorId, ""));
        assertEmptyPage(hostedAs(me, authorId, "?page=0&size=1"));
    }

    @Test
    void 나를_차단한_사람의_주최_모임도_빈_목록이다() throws Exception {
        long me = UserRows.insert(jdbc, "나");
        save("글", authorId, 6, 1, kst(3, 10));
        block(authorId, me);

        assertEmptyPage(hostedAs(me, authorId, ""));
    }

    @Test
    void 차단이_있어도_비로그인과_제3자와_본인에게는_주최_모임이_그대로_보인다() throws Exception {
        long me = UserRows.insert(jdbc, "나");
        long stranger = UserRows.insert(jdbc, "상관없는사람");
        long id = save("글", authorId, 6, 1, kst(3, 10));
        block(me, authorId);

        assertThat(pageIds(hosted(authorId, ""))).containsExactly(id);
        assertThat(pageIds(hostedAs(stranger, authorId, ""))).containsExactly(id);
        assertThat(pageIds(hostedAs(authorId, authorId, ""))).containsExactly(id);
        // 보는 사람은 토큰에서만 꺼낸다
        assertThat(pageIds(hosted(authorId, "?viewerId=" + me))).containsExactly(id);
    }

    @Test
    void 차단을_해제하면_주최_모임이_다시_보인다() throws Exception {
        long me = UserRows.insert(jdbc, "나");
        long id = save("글", authorId, 6, 1, kst(3, 10));
        block(me, authorId);
        assertEmptyPage(hostedAs(me, authorId, ""));

        mvc.perform(delete("/v1/blocks/" + authorId).header("Authorization", bearer(me))).andExpect(status().isNoContent());

        assertThat(pageIds(hostedAs(me, authorId, ""))).containsExactly(id);
    }

    @Test
    void 로그인하고_차단_관계여도_없는_회원은_404이고_잘못된_페이지는_400이다() throws Exception {
        long me = UserRows.insert(jdbc, "나");
        block(me, authorId);

        hostedAs(me, authorId + 9999, "").andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
        for (String query : new String[] {"?size=0", "?size=51", "?page=-1"}) {
            hostedAs(me, authorId, query).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        }
    }
}
