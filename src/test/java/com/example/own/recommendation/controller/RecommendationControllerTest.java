package com.example.own.recommendation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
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
import com.example.own.user.domain.Gender;
import com.example.own.user.domain.Level;
import com.example.own.user.domain.PreferredTime;
import com.example.own.user.domain.Region;
import com.example.own.user.domain.Sport;
import com.example.own.user.domain.SportPreference;
import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.temporal.TemporalAdjusters;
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

/** GET /v1/recommendations (FR-REC-01~03, BR-23). 나는 북구·배드민턴(초급)·주말 저녁을 고른 여성 회원이다. */
@SpringBootTest
@Transactional
class RecommendationControllerTest {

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
    long me;
    long host;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        me = UserRows.insert(jdbc, "나");
        host = UserRows.insert(jdbc, "주최자");
        UserRows.insertRegions(jdbc, me, GwangjuRegions.BUK_GU);
        UserRows.insertSports(jdbc, me, new SportPreference(Sport.BADMINTON, null, Level.BEGINNER));
        UserRows.insertPreferredTimes(jdbc, me, PreferredTime.WEEKEND_EVENING);
    }

    /** 앞으로 10~16일 사이 그 요일 그 시각 */
    private static Instant at(DayOfWeek day, int hour) {
        return ZonedDateTime.now(ClockConfig.SEOUL).plusDays(10).with(TemporalAdjusters.nextOrSame(day))
                .withHour(hour).withMinute(0).withSecond(0).withNano(0).toInstant();
    }

    private long save(long author, Sport sport, String sportOther, Region region, Instant start, PostConditions conditions) {
        Post post = Post.create(author, "글", sport, sportOther, region, "장소", start, start.plus(Duration.ofHours(2)),
                null, 6, conditions, List.of(), "설명", Instant.now());
        long id = posts.saveAndFlush(post).getId();
        em.clear();
        return id;
    }

    private long save(Instant start) {
        return save(host, Sport.BADMINTON, null, GwangjuRegions.BUK_GU, start, PostConditions.NONE);
    }

    private ResultActions recommend(String query) throws Exception {
        return mvc.perform(get("/v1/recommendations" + query)
                .header("Authorization", "Bearer " + tokenProvider.issueAccess(me).value()));
    }

    private List<Long> ids(String query) throws Exception {
        String body = recommend(query).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<Number> ids = JsonPath.read(body, "$.content[*].post.postId");
        return ids.stream().map(Number::longValue).toList();
    }

    // --- 후보 ---

    @Test
    void 내_지역과_종목이_모두_맞는_모집_중인_글을_준다() throws Exception {
        long match = save(at(DayOfWeek.SATURDAY, 19));

        recommend("").andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].post.postId").value(match))
                .andExpect(jsonPath("$.content[0].post.status").value("OPEN"))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.page").value(0));
    }

    @Test
    void 지역이_다르거나_종목이_다른_글은_후보가_아니다() throws Exception {
        save(host, Sport.BADMINTON, null, GwangjuRegions.NAM_GU, at(DayOfWeek.SATURDAY, 19), PostConditions.NONE);
        save(host, Sport.TENNIS, null, GwangjuRegions.BUK_GU, at(DayOfWeek.SATURDAY, 19), PostConditions.NONE);

        assertThat(ids("")).isEmpty();
    }

    @Test
    void 종목이_기타인_글은_뺀다() throws Exception {
        jdbc.update("delete from user_sports where user_id = ?", me);
        UserRows.insertSports(jdbc, me, new SportPreference(Sport.OTHER, "펜싱", Level.BEGINNER),
                new SportPreference(Sport.BADMINTON, null, Level.BEGINNER));
        save(host, Sport.OTHER, "펜싱", GwangjuRegions.BUK_GU, at(DayOfWeek.SATURDAY, 19), PostConditions.NONE);

        assertThat(ids("")).isEmpty();
    }

    @Test
    void 내가_쓴_글은_뺀다() throws Exception {
        save(me, Sport.BADMINTON, null, GwangjuRegions.BUK_GU, at(DayOfWeek.SATURDAY, 19), PostConditions.NONE);

        assertThat(ids("")).isEmpty();
    }

    @Test
    void 모집_중이_아닌_글은_뺀다() throws Exception {
        long closed = save(at(DayOfWeek.SATURDAY, 19));
        long cancelled = save(at(DayOfWeek.SATURDAY, 20));
        long pastDeadline = save(at(DayOfWeek.SATURDAY, 21));
        jdbc.update("update posts set status = 'CLOSED', closed_reason = 'CAPACITY' where id = ?", closed);
        jdbc.update("update posts set status = 'CANCELLED' where id = ?", cancelled);
        // 마감 시간이 지났는데 아직 모집 중으로 저장된 글도 서버 시간 기준으로 뺀다
        jdbc.update("update posts set deadline_at = ? where id = ?",
                java.sql.Timestamp.from(Instant.now().minusSeconds(60)), pastDeadline);
        em.clear();

        assertThat(ids("")).isEmpty();
    }

    @Test
    void 차단_관계인_사람의_글은_어느_쪽이_차단했든_뺀다() throws Exception {
        long blockedByMe = UserRows.insert(jdbc, "차단한사람");
        long blockedMe = UserRows.insert(jdbc, "나를차단");
        jdbc.update("insert into blocks (blocked_at, blocked_id, blocker_id) values (now(), ?, ?)", blockedByMe, me);
        jdbc.update("insert into blocks (blocked_at, blocked_id, blocker_id) values (now(), ?, ?)", me, blockedMe);
        save(blockedByMe, Sport.BADMINTON, null, GwangjuRegions.BUK_GU, at(DayOfWeek.SATURDAY, 19), PostConditions.NONE);
        save(blockedMe, Sport.BADMINTON, null, GwangjuRegions.BUK_GU, at(DayOfWeek.SATURDAY, 19), PostConditions.NONE);
        long ok = save(at(DayOfWeek.SATURDAY, 20));

        assertThat(ids("")).containsExactly(ok);
    }

    // --- 참가 조건 ---

    @Test
    void 수준_조건에_안_맞는_글은_뺀다() throws Exception {
        save(host, Sport.BADMINTON, null, GwangjuRegions.BUK_GU, at(DayOfWeek.SATURDAY, 19),
                new PostConditions(Level.INTERMEDIATE, Level.ADVANCED, null, null, null, null));
        long ok = save(host, Sport.BADMINTON, null, GwangjuRegions.BUK_GU, at(DayOfWeek.SATURDAY, 20),
                new PostConditions(Level.ENTRY, Level.INTERMEDIATE, null, null, null, null));

        assertThat(ids("")).containsExactly(ok);
    }

    @Test
    void 성별_조건에_안_맞는_글은_뺀다() throws Exception {
        // 나는 여성이다
        save(host, Sport.BADMINTON, null, GwangjuRegions.BUK_GU, at(DayOfWeek.SATURDAY, 19),
                new PostConditions(null, null, Gender.MALE, null, null, null));
        long ok = save(host, Sport.BADMINTON, null, GwangjuRegions.BUK_GU, at(DayOfWeek.SATURDAY, 20),
                new PostConditions(null, null, Gender.FEMALE, null, null, null));

        assertThat(ids("")).containsExactly(ok);
    }

    @Test
    void 나이_조건에_안_맞는_글은_뺀다() throws Exception {
        // 나는 2000-01-01생이라 20대 중반이다
        save(host, Sport.BADMINTON, null, GwangjuRegions.BUK_GU, at(DayOfWeek.SATURDAY, 19),
                new PostConditions(null, null, null, 40, 50, null));
        long ok = save(host, Sport.BADMINTON, null, GwangjuRegions.BUK_GU, at(DayOfWeek.SATURDAY, 20),
                new PostConditions(null, null, null, 20, 39, null));

        assertThat(ids("")).containsExactly(ok);
    }

    // --- 점수·정렬 ---

    @Test
    void 기본_정렬은_점수가_높은_순이고_같으면_일정이_가까운_순이다() throws Exception {
        long weekdayMorning = save(at(DayOfWeek.MONDAY, 9));       // 수준 (1점)
        long weekendMorning = save(at(DayOfWeek.SUNDAY, 9));       // 수준 + 주말 (2점)
        long weekendEveningLate = save(at(DayOfWeek.SATURDAY, 19).plus(Duration.ofDays(7))); // 3점
        long weekendEvening = save(at(DayOfWeek.SATURDAY, 19));    // 3점, 더 가깝다

        assertThat(ids("")).containsExactly(weekendEvening, weekendEveningLate, weekendMorning, weekdayMorning);
        assertThat(ids("?sort=SCORE")).containsExactly(weekendEvening, weekendEveningLate, weekendMorning, weekdayMorning);
    }

    @Test
    void 응답에_점수와_맞은_항목이_나간다() throws Exception {
        save(at(DayOfWeek.SATURDAY, 10)); // 수준, 주말만 맞는다

        recommend("").andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].score").value(2))
                .andExpect(jsonPath("$.content[0].matched.level").value(true))
                .andExpect(jsonPath("$.content[0].matched.dayType").value(true))
                .andExpect(jsonPath("$.content[0].matched.timeSlot").value(false));
    }

    @Test
    void 수준_조건이_없는_글은_수준이_맞은_것으로_센다() throws Exception {
        save(at(DayOfWeek.MONDAY, 9));

        recommend("").andExpect(jsonPath("$.content[0].matched.level").value(true))
                .andExpect(jsonPath("$.content[0].score").value(1));
    }

    @Test
    void 수준_조건이_있고_내_수준이_범위_안이면_수준이_맞는다() throws Exception {
        save(host, Sport.BADMINTON, null, GwangjuRegions.BUK_GU, at(DayOfWeek.MONDAY, 9),
                new PostConditions(Level.ENTRY, Level.INTERMEDIATE, null, null, null, null));

        recommend("").andExpect(jsonPath("$.content[0].matched.level").value(true));
    }

    @Test
    void 일정순은_시작이_가까운_순이다() throws Exception {
        long late = save(at(DayOfWeek.SATURDAY, 19).plus(Duration.ofDays(7)));
        long soon = save(at(DayOfWeek.MONDAY, 9));

        assertThat(ids("?sort=START_SOON")).containsExactly(soon, late);
    }

    @Test
    void 최신순은_먼저_쓴_글이_아래다() throws Exception {
        long older = save(at(DayOfWeek.SATURDAY, 19));
        long newer = save(at(DayOfWeek.SATURDAY, 20));
        jdbc.update("update posts set created_at = ? where id = ?", java.sql.Timestamp.from(Instant.now().minusSeconds(3600)), older);
        em.clear();

        assertThat(ids("?sort=LATEST")).containsExactly(newer, older);
    }

    @Test
    void 잘못된_sort는_400_INVALID_REQUEST() throws Exception {
        recommend("?sort=BEST").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    // --- 페이지 ---

    @Test
    void 페이지로_나눠서_준다() throws Exception {
        long first = save(at(DayOfWeek.SATURDAY, 19));
        long second = save(at(DayOfWeek.SATURDAY, 19).plus(Duration.ofDays(7)));
        long third = save(at(DayOfWeek.SATURDAY, 19).plus(Duration.ofDays(14)));

        assertThat(ids("?size=2&page=0")).containsExactly(first, second);
        recommend("?size=2&page=1").andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].post.postId").value(third))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.hasNext").value(false));
        assertThat(ids("?size=2&page=5")).isEmpty();
    }

    @Test
    void 페이지와_크기가_범위를_벗어나면_400_INVALID_REQUEST() throws Exception {
        recommend("?page=-1").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        recommend("?size=0").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        recommend("?size=51").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    // --- 빈 결과·권한 ---

    @Test
    void 맞는_글이_없으면_200과_빈_배열이다() throws Exception {
        recommend("").andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(0)))
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.hasNext").value(false));
    }

    @Test
    void 활동_지역이나_관심_종목이_없으면_빈_배열이다() throws Exception {
        save(at(DayOfWeek.SATURDAY, 19));
        jdbc.update("delete from user_regions where user_id = ?", me);
        em.clear();
        assertThat(ids("")).isEmpty();

        UserRows.insertRegions(jdbc, me, GwangjuRegions.BUK_GU);
        jdbc.update("delete from user_sports where user_id = ?", me);
        em.clear();
        assertThat(ids("")).isEmpty();
    }

    @Test
    void 토큰이_없으면_401_UNAUTHORIZED() throws Exception {
        mvc.perform(get("/v1/recommendations")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void 토큰의_회원이_DB에_없으면_404_USER_NOT_FOUND() throws Exception {
        mvc.perform(get("/v1/recommendations")
                        .header("Authorization", "Bearer " + tokenProvider.issueAccess(me + 1000).value()))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
    }
}
