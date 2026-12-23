package com.example.own.post.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.matchesPattern;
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
import com.example.own.user.domain.Gender;
import com.example.own.user.domain.Level;
import com.example.own.user.domain.Region;
import com.example.own.user.domain.Sport;
import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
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

/** contracts/api/03-posts.md의 GET /v1/posts: 목록, 검색, 필터, 정렬, 페이지네이션 (FR-POST-01~05). */
@SpringBootTest
@Transactional
class PostListControllerTest {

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
    int seq;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        authorId = UserRows.insert(jdbc, "셔틀콕");
    }

    /** 오늘로부터 daysAhead일 뒤 한국 시간 hour시 minute분 (초는 0). */
    private static Instant kst(int daysAhead, int hour, int minute) {
        return ZonedDateTime.now(ClockConfig.SEOUL).plusDays(daysAhead).withHour(hour).withMinute(minute)
                .withSecond(0).withNano(0).toInstant();
    }

    private PostBuilder post(String title) {
        return new PostBuilder(title);
    }

    /** 기본값: 배드민턴, 북구, 사흘 뒤 14시 시작(2시간), 마감은 시작과 같다, 정원 6, 조건 없음, 사진 없음. */
    class PostBuilder {
        String title;
        Sport sport = Sport.BADMINTON;
        String sportOther;
        Region region = GwangjuRegions.BUK_GU;
        Instant start = kst(3, 14, 0);
        Instant deadline;
        int capacity = 6;
        PostConditions conditions = PostConditions.NONE;
        List<String> images = List.of();
        Instant createdAt = Instant.now();
        long author = authorId;

        PostBuilder(String title) {
            this.title = title;
        }

        PostBuilder sport(Sport s) {
            sport = s;
            return this;
        }

        PostBuilder other(String name) {
            sport = Sport.OTHER;
            sportOther = name;
            return this;
        }

        PostBuilder region(Region r) {
            region = r;
            return this;
        }

        PostBuilder start(Instant s) {
            start = s;
            return this;
        }

        PostBuilder deadline(Instant d) {
            deadline = d;
            return this;
        }

        PostBuilder capacity(int c) {
            capacity = c;
            return this;
        }

        PostBuilder conditions(PostConditions c) {
            conditions = c;
            return this;
        }

        PostBuilder images(String... urls) {
            images = List.of(urls);
            return this;
        }

        PostBuilder createdAt(Instant t) {
            createdAt = t;
            return this;
        }

        PostBuilder author(long a) {
            author = a;
            return this;
        }

        long save() {
            Post post = Post.create(author, title, sport, sportOther, region, "장소", start, start.plus(Duration.ofHours(2)),
                    deadline, capacity, conditions, images, "설명", createdAt);
            long id = posts.saveAndFlush(post).getId();
            em.clear();
            return id;
        }
    }

    private void sql(String sql, Object... args) {
        em.flush();
        jdbc.update(sql, args);
        em.clear();
    }

    private ResultActions list(String query) throws Exception {
        return mvc.perform(get("/v1/posts" + (query.isEmpty() ? "" : "?" + query)));
    }

    private List<Long> ids(ResultActions result) throws Exception {
        String body = result.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<Number> ids = JsonPath.read(body, "$.content[*].postId");
        return ids.stream().map(Number::longValue).toList();
    }

    private List<Long> idsOf(String query) throws Exception {
        return ids(list(query));
    }

    /** 검색어에 특수문자가 있을 때: 주소에 직접 쓰지 않고 파라미터로 넘겨서 이중 인코딩을 피한다. */
    private List<Long> idsOfQuery(String q) throws Exception {
        return ids(mvc.perform(get("/v1/posts").param("q", q)));
    }

    // --- 기본 ---

    @Test
    void 로그인_없이_볼_수_있고_PostSummary_형식으로_준다() throws Exception {
        long id = post("주말 배드민턴 초보 모임").images("https://a/1.jpg", "https://a/2.jpg")
                .conditions(new PostConditions(Level.ENTRY, Level.BEGINNER, Gender.FEMALE, 20, 29, null)).save();

        list("")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].postId").value(id))
                .andExpect(jsonPath("$.content[0].title").value("주말 배드민턴 초보 모임"))
                .andExpect(jsonPath("$.content[0].sport").value("BADMINTON"))
                .andExpect(jsonPath("$.content[0].sportOther").doesNotExist())
                .andExpect(jsonPath("$.content[0].region").value("12300"))
                .andExpect(jsonPath("$.content[0].place").value("장소"))
                .andExpect(jsonPath("$.content[0].startAt", matchesPattern(".*\\+09:00")))
                .andExpect(jsonPath("$.content[0].endAt", matchesPattern(".*\\+09:00")))
                .andExpect(jsonPath("$.content[0].deadlineAt", matchesPattern(".*\\+09:00")))
                .andExpect(jsonPath("$.content[0].deadlineCustom").value(false))
                .andExpect(jsonPath("$.content[0].capacity").value(6))
                .andExpect(jsonPath("$.content[0].confirmedCount").value(1))
                .andExpect(jsonPath("$.content[0].status").value("OPEN"))
                .andExpect(jsonPath("$.content[0].closedReason").doesNotExist())
                .andExpect(jsonPath("$.content[0].conditions.levelMin").value("ENTRY"))
                .andExpect(jsonPath("$.content[0].conditions.gender").value("FEMALE"))
                .andExpect(jsonPath("$.content[0].conditions.ageMax").value(29))
                .andExpect(jsonPath("$.content[0].thumbnailUrl").value("https://a/1.jpg"))
                .andExpect(jsonPath("$.content[0].author.userId").value(authorId))
                .andExpect(jsonPath("$.content[0].author.nickname").value("셔틀콕"))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.hasNext").value(false));
    }

    @Test
    void 목록에는_상세_전용_필드와_개인정보가_없다() throws Exception {
        post("글").save();

        list("")
                .andExpect(jsonPath("$.content[0].description").doesNotExist())
                .andExpect(jsonPath("$.content[0].participants").doesNotExist())
                .andExpect(jsonPath("$.content[0].imageUrls").doesNotExist())
                .andExpect(jsonPath("$.content[0].author.email").doesNotExist())
                .andExpect(jsonPath("$.content[0].author.birthDate").doesNotExist());
    }

    @Test
    void 결과가_없으면_빈_배열이고_오류가_아니다() throws Exception {
        list("")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(0)))
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.totalPages").value(0))
                .andExpect(jsonPath("$.hasNext").value(false));
    }

    @Test
    void 조건에_맞는_글이_없어도_빈_배열이다() throws Exception {
        post("글").save();

        list("q=없는검색어").andExpect(status().isOk()).andExpect(jsonPath("$.content", hasSize(0)));
    }

    @Test
    void 잘못된_토큰이면_공개_API여도_401() throws Exception {
        mvc.perform(get("/v1/posts").header("Authorization", "Bearer not-a-token"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void 사진이_없으면_thumbnailUrl이_null이다() throws Exception {
        post("글").save();

        list("").andExpect(jsonPath("$.content[0].thumbnailUrl").value((Object) null));
    }

    @Test
    void 작성자가_다른_글은_각자의_작성자_정보가_붙는다() throws Exception {
        long other = UserRows.insert(jdbc, "스매시");
        long a = post("가").author(authorId).createdAt(Instant.now().minusSeconds(10)).save();
        long b = post("나").author(other).createdAt(Instant.now()).save();

        list("")
                .andExpect(jsonPath("$.content[0].postId").value(b))
                .andExpect(jsonPath("$.content[0].author.nickname").value("스매시"))
                .andExpect(jsonPath("$.content[1].postId").value(a))
                .andExpect(jsonPath("$.content[1].author.nickname").value("셔틀콕"));
    }

    // --- 페이지네이션 ---

    @Test
    void 페이지_번호와_크기로_나눈다() throws Exception {
        for (int i = 0; i < 5; i++) {
            post("글" + i).createdAt(Instant.now().minusSeconds(100 - i)).save();
        }

        list("page=0&size=2").andExpect(jsonPath("$.content", hasSize(2))).andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(2)).andExpect(jsonPath("$.totalElements").value(5))
                .andExpect(jsonPath("$.totalPages").value(3)).andExpect(jsonPath("$.hasNext").value(true));
        list("page=1&size=2").andExpect(jsonPath("$.content", hasSize(2))).andExpect(jsonPath("$.hasNext").value(true));
        list("page=2&size=2").andExpect(jsonPath("$.content", hasSize(1))).andExpect(jsonPath("$.hasNext").value(false));
        list("page=3&size=2").andExpect(jsonPath("$.content", hasSize(0))).andExpect(jsonPath("$.totalElements").value(5));
    }

    @Test
    void 페이지를_넘겨도_같은_글이_겹치거나_빠지지_않는다() throws Exception {
        for (int i = 0; i < 5; i++) {
            post("글" + i).createdAt(Instant.now().minusSeconds(100 - i)).save();
        }
        List<Long> all = idsOf("size=50");

        List<Long> paged = new java.util.ArrayList<>();
        paged.addAll(idsOf("page=0&size=2"));
        paged.addAll(idsOf("page=1&size=2"));
        paged.addAll(idsOf("page=2&size=2"));

        assertThat(paged).containsExactlyElementsOf(all);
    }

    @Test
    void 크기_50은_되고_51_0_음수는_400이다() throws Exception {
        list("size=50").andExpect(status().isOk()).andExpect(jsonPath("$.size").value(50));
        list("size=51").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        list("size=0").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        list("size=-1").andExpect(status().isBadRequest());
        list("page=-1").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    void 페이지와_크기가_숫자가_아니면_400이다() throws Exception {
        list("page=abc").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        list("size=many").andExpect(status().isBadRequest());
    }

    // --- 검색어 ---

    @Test
    void 검색어는_제목에_들어_있으면_찾고_대소문자를_구분하지_않는다() throws Exception {
        long hit = post("Sunday Run Club").sport(Sport.RUNNING).save();
        post("다른 모임").sport(Sport.SOCCER).save();

        assertThat(idsOf("q=sunday")).containsExactly(hit);
        assertThat(idsOf("q=RUN C")).containsExactly(hit);
        assertThat(idsOf("q=다른")).hasSize(1).doesNotContain(hit);
    }

    @Test
    void 검색어는_종목_이름으로도_찾는다() throws Exception {
        long badminton = post("주말 모임").sport(Sport.BADMINTON).save();
        long soccer = post("주말 모임2").sport(Sport.SOCCER).save();

        assertThat(idsOf("q=배드민턴")).containsExactly(badminton);
        assertThat(idsOf("q=축")).containsExactly(soccer);
    }

    @Test
    void 검색어는_기타_종목의_직접_입력_이름으로도_찾는다() throws Exception {
        long fencing = post("검술 모임").other("펜싱").save();
        post("다른 모임").save();

        assertThat(idsOf("q=펜싱")).containsExactly(fencing);
    }

    @Test
    void 기타_종목은_기타라는_이름으로도_찾는다() throws Exception {
        long other = post("특이한 모임").other("펜싱").save();
        post("배드민턴 모임").save();

        assertThat(idsOf("q=기타")).containsExactly(other);
    }

    @Test
    void 검색어의_퍼센트와_밑줄은_글자_그대로_찾는다() throws Exception {
        long percent = post("100% 참가").save();
        long underscore = post("a_b 모임").save();
        post("그냥 모임").save();

        assertThat(idsOfQuery("%")).containsExactly(percent);
        assertThat(idsOfQuery("_")).containsExactly(underscore);
        assertThat(idsOfQuery("a_b")).containsExactly(underscore);
    }

    @Test
    void 비어_있는_검색어는_조건으로_걸지_않는다() throws Exception {
        post("가").save();
        post("나").save();

        assertThat(idsOf("q=")).hasSize(2);
        assertThat(idsOfQuery("  ")).hasSize(2);
    }

    // --- 지역·종목 ---

    @Test
    void 지역은_여러_개를_쉼표로_보내면_그중_하나에_맞는_글을_준다() throws Exception {
        long buk = post("북구").region(GwangjuRegions.BUK_GU).save();
        long gwangsan = post("광산구").region(GwangjuRegions.GWANGSAN_GU).save();
        post("동구").region(GwangjuRegions.DONG_GU).save();

        assertThat(idsOf("region=12300")).containsExactly(buk);
        assertThat(idsOf("region=12300,12330")).containsExactlyInAnyOrder(buk, gwangsan);
    }

    @Test
    void 전국_시군구_코드로_찾고_이름이_같은_다른_시도의_구는_섞이지_않는다() throws Exception {
        long gangnam = post("강남").region(Region.of("11680")).save();
        long busanBuk = post("부산 북구").region(Region.of("26320")).save();
        long gwangjuBuk = post("광주 북구").region(GwangjuRegions.BUK_GU).save();

        assertThat(idsOf("region=11680")).containsExactly(gangnam);
        assertThat(idsOf("region=26320")).containsExactly(busanBuk);
        assertThat(idsOf("region=11680,12300")).containsExactlyInAnyOrder(gangnam, gwangjuBuk);
    }

    @Test
    void 종목은_여러_개를_쉼표로_보낼_수_있다() throws Exception {
        long badminton = post("가").sport(Sport.BADMINTON).save();
        long soccer = post("나").sport(Sport.SOCCER).save();
        post("다").sport(Sport.TENNIS).save();

        assertThat(idsOf("sport=SOCCER")).containsExactly(soccer);
        assertThat(idsOf("sport=BADMINTON,SOCCER")).containsExactlyInAnyOrder(badminton, soccer);
    }

    @Test
    void 알_수_없는_지역_종목_시간대_수준_상태_정렬_값은_400이다() throws Exception {
        for (String query : new String[] {"region=SEOUL", "region=BUK_GU", "region=99999", "sport=CHESS", "timeSlot=NOON", "level=GOD", "status=DONE", "sort=RANDOM",
                "region=12300,SEOUL"}) {
            list(query).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        }
    }

    // --- 날짜 범위 ---

    @Test
    void 날짜_범위는_양쪽_날짜를_모두_포함하고_한국_시간_날짜_기준이다() throws Exception {
        LocalDate day = LocalDate.now(ClockConfig.SEOUL).plusDays(5);
        long beforeStart = post("전날 끝").start(kst(4, 23, 59)).save();
        long startOfDay = post("당일 0시").start(kst(5, 0, 0)).save();
        long endOfDay = post("당일 23시59분").start(kst(5, 23, 59)).save();
        long nextDay = post("다음날 0시").start(kst(6, 0, 0)).save();

        assertThat(idsOf("dateFrom=" + day + "&dateTo=" + day)).containsExactlyInAnyOrder(startOfDay, endOfDay);
        assertThat(idsOf("dateFrom=" + day + "&dateTo=" + day.plusDays(1))).containsExactlyInAnyOrder(startOfDay, endOfDay, nextDay);
        assertThat(idsOf("dateFrom=" + day.minusDays(1) + "&dateTo=" + day)).containsExactlyInAnyOrder(beforeStart, startOfDay, endOfDay);
    }

    @Test
    void 날짜_한쪽만_보내도_된다() throws Exception {
        long early = post("일찍").start(kst(2, 10, 0)).save();
        long late = post("늦게").start(kst(8, 10, 0)).save();
        LocalDate middle = LocalDate.now(ClockConfig.SEOUL).plusDays(5);

        assertThat(idsOf("dateFrom=" + middle)).containsExactly(late);
        assertThat(idsOf("dateTo=" + middle)).containsExactly(early);
    }

    @Test
    void 시작_날짜가_끝_날짜보다_늦거나_형식이_틀리면_400이다() throws Exception {
        list("dateFrom=2026-12-20&dateTo=2026-12-19").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        list("dateFrom=12/20").andExpect(status().isBadRequest());
        list("dateTo=내일").andExpect(status().isBadRequest());
    }

    // --- 시간대 ---

    @Test
    void 시간대는_시작_시각의_한국_시간으로_가른다_경계_시각_포함() throws Exception {
        long h0000 = post("0시").start(kst(3, 0, 0)).save();
        long h0559 = post("5시59분").start(kst(3, 5, 59)).save();
        long h0600 = post("6시").start(kst(3, 6, 0)).save();
        long h1159 = post("11시59분").start(kst(3, 11, 59)).save();
        long h1200 = post("12시").start(kst(3, 12, 0)).save();
        long h1759 = post("17시59분").start(kst(3, 17, 59)).save();
        long h1800 = post("18시").start(kst(3, 18, 0)).save();
        long h2159 = post("21시59분").start(kst(3, 21, 59)).save();
        long h2200 = post("22시").start(kst(3, 22, 0)).save();
        long h2359 = post("23시59분").start(kst(3, 23, 59)).save();

        assertThat(idsOf("timeSlot=MORNING")).containsExactlyInAnyOrder(h0600, h1159);
        assertThat(idsOf("timeSlot=AFTERNOON")).containsExactlyInAnyOrder(h1200, h1759);
        assertThat(idsOf("timeSlot=EVENING")).containsExactlyInAnyOrder(h1800, h2159);
        assertThat(idsOf("timeSlot=NIGHT")).containsExactlyInAnyOrder(h0000, h0559, h2200, h2359);
        assertThat(idsOf("timeSlot=MORNING,EVENING")).containsExactlyInAnyOrder(h0600, h1159, h1800, h2159);
    }

    @Test
    void 모임_일정을_바꾸면_시간대도_따라_바뀐다() throws Exception {
        long id = post("옮길 글").start(kst(3, 9, 0)).save();
        assertThat(idsOf("timeSlot=MORNING")).containsExactly(id);

        Post post = posts.findById(id).orElseThrow();
        Instant newStart = kst(4, 20, 0);
        post.changeSchedule(newStart, newStart.plusSeconds(7200), null, GwangjuRegions.BUK_GU, "장소", null, Instant.now());
        posts.saveAndFlush(post);
        em.clear();

        assertThat(idsOf("timeSlot=MORNING")).isEmpty();
        assertThat(idsOf("timeSlot=EVENING")).containsExactly(id);
    }

    // --- 운동 수준 ---

    @Test
    void 수준을_보내면_그_수준이_참가할_수_있는_모임만_준다_조건_없는_모임_포함() throws Exception {
        long none = post("조건 없음").save();
        long range = post("초급~중급").conditions(new PostConditions(Level.BEGINNER, Level.INTERMEDIATE, null, null, null, null)).save();
        long onlyMin = post("중급 이상").conditions(new PostConditions(Level.INTERMEDIATE, null, null, null, null, null)).save();
        long onlyMax = post("초급 이하").conditions(new PostConditions(null, Level.BEGINNER, null, null, null, null)).save();
        long advanced = post("고급 이상").conditions(new PostConditions(Level.ADVANCED, null, null, null, null, null)).save();
        long onlyGender = post("여성만").conditions(new PostConditions(null, null, Gender.FEMALE, null, null, null)).save();

        assertThat(idsOf("level=ENTRY")).containsExactlyInAnyOrder(none, onlyMax, onlyGender);
        assertThat(idsOf("level=BEGINNER")).containsExactlyInAnyOrder(none, range, onlyMax, onlyGender);
        assertThat(idsOf("level=INTERMEDIATE")).containsExactlyInAnyOrder(none, range, onlyMin, onlyGender);
        assertThat(idsOf("level=ADVANCED")).containsExactlyInAnyOrder(none, onlyMin, advanced, onlyGender);
    }

    // --- 상태 ---

    @Test
    void 상태를_안_보내면_모집_중인_글만_준다() throws Exception {
        long open = post("모집 중").save();
        long closed = post("모집 완료").save();
        long cancelled = post("모집 취소").save();
        long ended = post("종료").save();
        sql("update posts set status = 'CLOSED', closed_reason = 'CAPACITY' where id = ?", closed);
        sql("update posts set status = 'CANCELLED' where id = ?", cancelled);
        sql("update posts set status = 'ENDED' where id = ?", ended);

        assertThat(idsOf("")).containsExactly(open);
        assertThat(idsOf("status=OPEN")).containsExactly(open);
        assertThat(idsOf("status=CLOSED")).containsExactly(closed);
        assertThat(idsOf("status=ENDED")).containsExactly(ended);
        assertThat(idsOf("status=CANCELLED")).containsExactly(cancelled);
    }

    @Test
    void ALL은_모집_중_모집_완료_종료를_주고_모집_취소는_뺀다() throws Exception {
        long open = post("모집 중").save();
        long closed = post("모집 완료").save();
        long cancelled = post("모집 취소").save();
        long ended = post("종료").save();
        sql("update posts set status = 'CLOSED', closed_reason = 'CAPACITY' where id = ?", closed);
        sql("update posts set status = 'CANCELLED' where id = ?", cancelled);
        sql("update posts set status = 'ENDED' where id = ?", ended);

        assertThat(idsOf("status=ALL")).containsExactlyInAnyOrder(open, closed, ended).doesNotContain(cancelled);
    }

    @Test
    void 마감이_지났는데_아직_모집_중으로_저장된_글은_모집_완료로_걸러지고_보인다() throws Exception {
        long stale = post("자동 마감 전").save();
        sql("update posts set deadline_at = ? where id = ?", Timestamp.from(Instant.now().minusSeconds(60)), stale);

        assertThat(idsOf("status=OPEN")).isEmpty();
        assertThat(idsOf("status=CLOSED")).containsExactly(stale);
        list("status=CLOSED").andExpect(jsonPath("$.content[0].status").value("CLOSED"))
                .andExpect(jsonPath("$.content[0].closedReason").value("DEADLINE"));
    }

    @Test
    void 종료_시간이_지났는데_아직_저장된_상태가_종료가_아닌_글은_종료로_걸러진다() throws Exception {
        long staleOpen = post("자동 종료 전 모집 중").save();
        long staleClosed = post("자동 종료 전 모집 완료").save();
        for (long id : new long[] {staleOpen, staleClosed}) {
            sql("update posts set start_at = ?, end_at = ?, deadline_at = ? where id = ?", Timestamp.from(Instant.now().minusSeconds(7200)),
                    Timestamp.from(Instant.now().minusSeconds(60)), Timestamp.from(Instant.now().minusSeconds(7200)), id);
        }
        sql("update posts set status = 'CLOSED', closed_reason = 'DEADLINE' where id = ?", staleClosed);

        assertThat(idsOf("status=OPEN")).isEmpty();
        assertThat(idsOf("status=CLOSED")).isEmpty();
        assertThat(idsOf("status=ENDED")).containsExactlyInAnyOrder(staleOpen, staleClosed);
        list("status=ENDED").andExpect(jsonPath("$.content[0].status").value("ENDED"))
                .andExpect(jsonPath("$.content[0].closedReason").doesNotExist());
    }

    @Test
    void 정원으로_닫힌_글은_마감이_지나도_모집_완료로_걸러진다() throws Exception {
        long id = post("정원").save();
        sql("update posts set status = 'CLOSED', closed_reason = 'CAPACITY', deadline_at = ? where id = ?",
                Timestamp.from(Instant.now().minusSeconds(60)), id);

        assertThat(idsOf("status=CLOSED")).containsExactly(id);
        assertThat(idsOf("status=OPEN")).isEmpty();
    }

    @Test
    void 모집_취소된_글은_종료_시간이_지나도_모집_취소로_걸러진다() throws Exception {
        long id = post("취소").save();
        sql("update posts set status = 'CANCELLED', start_at = ?, end_at = ?, deadline_at = ? where id = ?",
                Timestamp.from(Instant.now().minusSeconds(7200)), Timestamp.from(Instant.now().minusSeconds(60)),
                Timestamp.from(Instant.now().minusSeconds(7200)), id);

        assertThat(idsOf("status=CANCELLED")).containsExactly(id);
        assertThat(idsOf("status=ENDED")).isEmpty();
        assertThat(idsOf("status=ALL")).isEmpty();
    }

    // --- 정렬 ---

    @Test
    void 정렬을_안_보내면_최신순이다_같은_시각이면_번호가_큰_글이_먼저() throws Exception {
        Instant same = Instant.now();
        long oldest = post("오래된").createdAt(same.minusSeconds(100)).save();
        long a = post("같은시각1").createdAt(same).save();
        long b = post("같은시각2").createdAt(same).save();

        assertThat(idsOf("")).containsExactly(b, a, oldest);
        assertThat(idsOf("sort=LATEST")).containsExactly(b, a, oldest);
    }

    @Test
    void 일정순은_시작이_빠른_순이다() throws Exception {
        long late = post("늦게").start(kst(7, 10, 0)).save();
        long soon = post("곧").start(kst(2, 10, 0)).save();
        long middle = post("중간").start(kst(4, 10, 0)).save();

        assertThat(idsOf("sort=START_SOON")).containsExactly(soon, middle, late);
    }

    @Test
    void 남은_자리순은_남은_자리가_많은_순이고_같으면_일정이_빠른_순이다() throws Exception {
        long few = post("2자리").capacity(3).start(kst(3, 10, 0)).save();     // 남은 자리 2
        long many = post("9자리").capacity(10).start(kst(5, 10, 0)).save();   // 남은 자리 9
        long tieLate = post("5자리 늦음").capacity(6).start(kst(6, 10, 0)).save();  // 남은 자리 5
        long tieSoon = post("5자리 빠름").capacity(6).start(kst(4, 10, 0)).save();  // 남은 자리 5

        assertThat(idsOf("sort=REMAINING")).containsExactly(many, tieSoon, tieLate, few);
    }

    @Test
    void 마감_임박순은_마감_시간이_가까운_순이다() throws Exception {
        long far = post("마감 먼").start(kst(7, 10, 0)).save();                       // 마감 = 시작(7일 뒤)
        long near = post("마감 가까운").start(kst(7, 10, 0)).deadline(kst(1, 10, 0)).save();
        long middle = post("마감 중간").start(kst(7, 10, 0)).deadline(kst(3, 10, 0)).save();

        assertThat(idsOf("sort=DEADLINE_SOON")).containsExactly(near, middle, far);
    }

    // --- 여러 조건을 함께 ---

    @Test
    void 필터를_여러_개_같이_쓰면_모두_만족하는_글만_준다() throws Exception {
        long hit = post("저녁 북구 배드민턴").region(GwangjuRegions.BUK_GU).sport(Sport.BADMINTON).start(kst(3, 19, 0)).save();
        post("아침 북구 배드민턴").region(GwangjuRegions.BUK_GU).sport(Sport.BADMINTON).start(kst(3, 8, 0)).save();
        post("저녁 동구 배드민턴").region(GwangjuRegions.DONG_GU).sport(Sport.BADMINTON).start(kst(3, 19, 0)).save();
        post("저녁 북구 축구").region(GwangjuRegions.BUK_GU).sport(Sport.SOCCER).start(kst(3, 19, 0)).save();
        post("저녁 북구 배드민턴 고급").region(GwangjuRegions.BUK_GU).sport(Sport.BADMINTON).start(kst(3, 19, 0))
                .conditions(new PostConditions(Level.ADVANCED, null, null, null, null, null)).save();

        String day = LocalDate.now(ClockConfig.SEOUL).plusDays(3).toString();
        assertThat(idsOf("region=12300&sport=BADMINTON&timeSlot=EVENING&level=BEGINNER&dateFrom=" + day + "&dateTo=" + day
                + "&q=저녁&status=OPEN&sort=START_SOON")).containsExactly(hit);
    }

    @Test
    void 필터와_페이지네이션을_함께_써도_전체_개수가_필터_기준이다() throws Exception {
        for (int i = 0; i < 5; i++) {
            post("북구" + i).region(GwangjuRegions.BUK_GU).createdAt(Instant.now().minusSeconds(10 - i)).save();
        }
        post("동구").region(GwangjuRegions.DONG_GU).save();

        list("region=12300&size=2&page=1").andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.totalElements").value(5)).andExpect(jsonPath("$.totalPages").value(3))
                .andExpect(jsonPath("$.hasNext").value(true));
    }

    // --- 차단 (BR-25) ---

    private void block(long blocker, long blocked) {
        sql("insert into blocks (blocker_id, blocked_id, blocked_at) values (?, ?, '2026-12-21 00:00:00')", blocker, blocked);
    }

    private ResultActions listAs(long viewerId, String query) throws Exception {
        return mvc.perform(get("/v1/posts" + (query.isEmpty() ? "" : "?" + query))
                .header("Authorization", "Bearer " + tokenProvider.issueAccess(viewerId).value()));
    }

    @Test
    void 차단_관계인_사람의_글은_어느_쪽이_차단했든_목록과_전체_개수에서_뺀다() throws Exception {
        long me = UserRows.insert(jdbc, "나");
        long blockedByMe = UserRows.insert(jdbc, "차단한사람");
        long blockedMe = UserRows.insert(jdbc, "나를차단");
        long visible = post("상관없는 사람 글").save();
        long mine = post("내 글").author(me).save();
        post("내가 차단한 사람 글").author(blockedByMe).save();
        post("나를 차단한 사람 글").author(blockedMe).save();
        block(me, blockedByMe);
        block(blockedMe, me);

        listAs(me, "").andExpect(jsonPath("$.totalElements").value(2));
        assertThat(ids(listAs(me, ""))).containsExactlyInAnyOrder(visible, mine);
    }

    @Test
    void 차단은_두_사람_사이에만_적용돼서_비로그인과_다른_회원에게는_모두_보인다() throws Exception {
        long me = UserRows.insert(jdbc, "나");
        long stranger = UserRows.insert(jdbc, "상관없는사람");
        long id = post("차단당한 사람 글").save();
        block(me, authorId);

        assertThat(ids(listAs(me, ""))).isEmpty();
        assertThat(idsOf("")).containsExactly(id);
        assertThat(ids(listAs(stranger, ""))).containsExactly(id);
    }

    @Test
    void 차단한_사람의_글은_검색_필터_상태를_바꿔도_나오지_않는다() throws Exception {
        long me = UserRows.insert(jdbc, "나");
        long open = post("저녁 배드민턴").save();
        long cancelled = post("취소된 배드민턴").save();
        sql("update posts set status = 'CANCELLED' where id = ?", cancelled);
        block(authorId, me);

        assertThat(idsOf("status=ALL&sport=BADMINTON")).containsExactly(open);
        assertThat(ids(listAs(me, "status=ALL&sport=BADMINTON"))).isEmpty();
        assertThat(ids(listAs(me, "status=CANCELLED"))).isEmpty();
        assertThat(ids(listAs(me, "sort=REMAINING&region=12300"))).isEmpty();
        // 종목 이름 검색은 조건끼리 or로 묶이므로 차단 조건이 그 밖에 걸리는지 본다
        assertThat(ids(mvc.perform(get("/v1/posts").param("q", "배드민턴")
                .header("Authorization", "Bearer " + tokenProvider.issueAccess(me).value())))).isEmpty();
    }

    @Test
    void 차단한_사람의_글이_섞여_있어도_페이지_크기와_전체_페이지_수가_맞는다() throws Exception {
        long me = UserRows.insert(jdbc, "나");
        long blocked = UserRows.insert(jdbc, "차단한사람");
        Instant now = Instant.now();
        long[] visible = new long[5];
        // 최신순으로 차단한 사람의 글과 번갈아 나오게 넣는다
        for (int i = 0; i < 5; i++) {
            visible[i] = post("보이는 글" + i).createdAt(now.minusSeconds(100 - i * 10L)).save();
            post("숨길 글" + i).author(blocked).createdAt(now.minusSeconds(95 - i * 10L)).save();
        }
        block(me, blocked);

        listAs(me, "size=2&page=0").andExpect(jsonPath("$.totalElements").value(5))
                .andExpect(jsonPath("$.totalPages").value(3)).andExpect(jsonPath("$.hasNext").value(true));
        assertThat(ids(listAs(me, "size=2&page=0"))).containsExactly(visible[4], visible[3]);
        assertThat(ids(listAs(me, "size=2&page=1"))).containsExactly(visible[2], visible[1]);
        assertThat(ids(listAs(me, "size=2&page=2"))).containsExactly(visible[0]);
        listAs(me, "size=2&page=2").andExpect(jsonPath("$.hasNext").value(false));
        list("size=2&page=0").andExpect(jsonPath("$.totalElements").value(10));
    }

    @Test
    void 차단을_해제하면_다시_목록에_나온다() throws Exception {
        long me = UserRows.insert(jdbc, "나");
        long id = post("글").save();
        block(me, authorId);
        assertThat(ids(listAs(me, ""))).isEmpty();

        mvc.perform(delete("/v1/blocks/" + authorId)
                        .header("Authorization", "Bearer " + tokenProvider.issueAccess(me).value()))
                .andExpect(status().isNoContent());

        assertThat(ids(listAs(me, ""))).containsExactly(id);
    }

    @Test
    void 쿼리로_보낸_userId는_믿지_않는다() throws Exception {
        long me = UserRows.insert(jdbc, "나");
        long id = post("글").save();
        block(me, authorId);

        assertThat(idsOf("userId=" + me)).containsExactly(id);
    }
}
