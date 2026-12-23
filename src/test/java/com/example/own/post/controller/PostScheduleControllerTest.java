package com.example.own.post.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.post.domain.ClosedReason;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostConditions;
import com.example.own.post.domain.PostStatus;
import com.example.own.post.repository.PostRepository;
import com.example.own.support.GwangjuRegions;
import com.example.own.support.UserRows;
import com.example.own.user.domain.Sport;
import jakarta.persistence.EntityManager;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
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

/** contracts/api/03-posts.md의 PATCH /v1/posts/{postId}/schedule, PRD BR-03~05, 6장 전이표. */
@SpringBootTest
@Transactional
class PostScheduleControllerTest {

    static final DateTimeFormatter ISO = DateTimeFormatter.ISO_OFFSET_DATE_TIME;
    static final ZoneOffset KST = ZoneOffset.ofHours(9);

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
    long otherId;
    long postId;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        authorId = UserRows.insert(jdbc, "셔틀콕");
        otherId = UserRows.insert(jdbc, "스매시");
        postId = savePost();
    }

    /** 정원 6, 확정 1. 시작은 이틀 뒤, 종료는 시작 2시간 뒤, 마감은 시작과 같다(직접 정하지 않음). */
    private long savePost() {
        Instant start = Instant.now().plus(Duration.ofDays(2)).truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        Post post = Post.create(authorId, "주말 배드민턴 초보 모임", Sport.BADMINTON, null, GwangjuRegions.BUK_GU, "운암동 국민체육센터",
                start, start.plus(Duration.ofHours(2)), null, 6, PostConditions.NONE, List.of(), "라켓 빌려드려요.",
                Instant.now());
        long id = posts.saveAndFlush(post).getId();
        em.clear();
        return id;
    }

    private void sql(String sql, Object... args) {
        em.flush();
        jdbc.update(sql, args);
        em.clear();
    }

    private Post reload() {
        em.flush();
        em.clear();
        return posts.findById(postId).orElseThrow();
    }

    private static String at(Duration fromNow) {
        return OffsetDateTime.now(KST).plus(fromNow).withNano(0).format(ISO);
    }

    private static Timestamp ts(Duration fromNow) {
        return Timestamp.from(Instant.now().plus(fromNow));
    }

    /** 닫힌(마감) 상태로 만든다. 마감 시간은 1분 전, 시작은 1시간 뒤. */
    private void closeByDeadline(int confirmed) {
        sql("update posts set status = 'CLOSED', closed_reason = 'DEADLINE', confirmed_count = ?, "
                        + "start_at = ?, end_at = ?, deadline_at = ? where id = ?",
                confirmed, ts(Duration.ofHours(1)), ts(Duration.ofHours(3)), ts(Duration.ofMinutes(-1)), postId);
    }

    private String body(String startAt, String endAt, String deadlineAt, String place, String reopen) {
        return """
                {
                  "startAt": "%s",
                  "endAt": "%s",
                  "deadlineAt": %s,
                  "region": "12240",
                  "place": "%s",
                  "reopen": %s
                }
                """.formatted(startAt, endAt, deadlineAt == null ? "null" : "\"" + deadlineAt + "\"", place, reopen);
    }

    /** 새 일정: 사흘 뒤 시작, 2시간 모임. */
    private String body(String deadlineAt, String reopen) {
        return body(at(Duration.ofDays(3)), at(Duration.ofDays(3).plusHours(2)), deadlineAt, "상무시민공원", reopen);
    }

    private ResultActions change(String json) throws Exception {
        return change(json, authorId);
    }

    private ResultActions change(String json, long asUser) throws Exception {
        return mvc.perform(patch("/v1/posts/" + postId + "/schedule")
                .header("Authorization", "Bearer " + tokenProvider.issueAccess(asUser).value())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private void assertRejected(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }

    // --- 기본 동작 ---

    @Test
    void 일정과_장소를_바꾸면_200과_post_reopened를_준다() throws Exception {
        String start = at(Duration.ofDays(3));

        change(body(start, at(Duration.ofDays(3).plusHours(2)), null, "상무시민공원", "null"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reopened").value(false))
                .andExpect(jsonPath("$.post.postId").value(postId))
                .andExpect(jsonPath("$.post.startAt").value(start))
                .andExpect(jsonPath("$.post.startAt", matchesPattern(".*\\+09:00")))
                .andExpect(jsonPath("$.post.place").value("상무시민공원"))
                .andExpect(jsonPath("$.post.region").value("12240"))
                .andExpect(jsonPath("$.post.status").value("OPEN"))
                .andExpect(jsonPath("$.post.deadlineAt").value(start))
                .andExpect(jsonPath("$.post.deadlineCustom").value(false));

        Post saved = reload();
        assertThat(saved.getPlace()).isEqualTo("상무시민공원");
        assertThat(saved.getRegion()).isEqualTo(GwangjuRegions.SEO_GU);
    }

    @Test
    void 마감_시간을_정하면_deadlineCustom이_true다() throws Exception {
        String deadline = at(Duration.ofDays(1));

        change(body(deadline, "null"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.post.deadlineAt").value(deadline))
                .andExpect(jsonPath("$.post.deadlineCustom").value(true));
    }

    @Test
    void 정원과_확정_인원과_제목은_그대로다() throws Exception {
        change(body(null, "null")).andExpect(status().isOk());

        Post saved = reload();
        assertThat(saved.getCapacity()).isEqualTo(6);
        assertThat(saved.getConfirmedCount()).isEqualTo(1);
        assertThat(saved.getTitle()).isEqualTo("주말 배드민턴 초보 모임");
    }

    // --- 시간 규칙 (BR-03) ---

    @Test
    void 시작_시간을_과거로_바꾸면_START_IN_PAST() throws Exception {
        assertRejected(change(body(at(Duration.ofHours(-1)), at(Duration.ofHours(1)), null, "장소", "null")),
                400, "INVALID_SCHEDULE");
        change(body(at(Duration.ofHours(-1)), at(Duration.ofHours(1)), null, "장소", "null"))
                .andExpect(jsonPath("$.details[0].reason").value("START_IN_PAST"));
    }

    @Test
    void 시작_시간을_30일_넘게_바꾸면_START_TOO_FAR() throws Exception {
        String json = body(at(Duration.ofDays(31)), at(Duration.ofDays(31).plusHours(2)), null, "장소", "null");
        assertRejected(change(json), 400, "INVALID_SCHEDULE");
        change(json).andExpect(jsonPath("$.details[0].reason").value("START_TOO_FAR"));
    }

    @Test
    void 종료_시간이_시작보다_빠르면_END_BEFORE_START() throws Exception {
        String json = body(at(Duration.ofDays(3)), at(Duration.ofDays(2)), null, "장소", "null");
        assertRejected(change(json), 400, "INVALID_SCHEDULE");
        change(json).andExpect(jsonPath("$.details[0].reason").value("END_BEFORE_START"));
    }

    @Test
    void 마감_시간이_시작보다_뒤면_DEADLINE_AFTER_START() throws Exception {
        String json = body(at(Duration.ofDays(3)), at(Duration.ofDays(3).plusHours(2)), at(Duration.ofDays(4)), "장소", "null");
        assertRejected(change(json), 400, "INVALID_SCHEDULE");
        change(json).andExpect(jsonPath("$.details[0].reason").value("DEADLINE_AFTER_START"));
    }

    @Test
    void 일정_검증에_실패하면_장소도_바뀌지_않는다() throws Exception {
        assertRejected(change(body(at(Duration.ofDays(31)), at(Duration.ofDays(31).plusHours(2)), null, "바뀌면 안 됨", "null")),
                400, "INVALID_SCHEDULE");

        assertThat(reload().getPlace()).isEqualTo("운암동 국민체육센터");
    }

    @Test
    void 시작_시간을_바꾸지_않으면_현재_이후_검사를_하지_않는다_모임이_시작한_뒤_장소만_바꾸기() throws Exception {
        // 모임이 30분 전에 시작해 지금 진행 중. 시작 시간은 그대로 두고 장소만 바꾼다
        Instant start = Instant.now().minusSeconds(1800).truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        sql("update posts set start_at = ?, end_at = ?, deadline_at = ?, status = 'CLOSED', closed_reason = 'DEADLINE' where id = ?",
                Timestamp.from(start), Timestamp.from(start.plusSeconds(7200)), Timestamp.from(start), postId);

        String startAt = OffsetDateTime.ofInstant(start, KST).format(ISO);
        String endAt = OffsetDateTime.ofInstant(start.plusSeconds(7200), KST).format(ISO);

        change(body(startAt, endAt, null, "옮긴 장소", "null"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.post.place").value("옮긴 장소"))
                .andExpect(jsonPath("$.post.status").value("CLOSED"));
    }

    @Test
    void 시작한_모임의_시작_시간을_다른_과거로_바꾸면_START_IN_PAST() throws Exception {
        Instant start = Instant.now().minusSeconds(1800);
        sql("update posts set start_at = ?, end_at = ?, deadline_at = ? where id = ?",
                Timestamp.from(start), Timestamp.from(start.plusSeconds(7200)), Timestamp.from(start), postId);

        assertRejected(change(body(at(Duration.ofHours(-1)), at(Duration.ofHours(1)), null, "장소", "null")),
                400, "INVALID_SCHEDULE");
    }

    // --- 상태 전이 (PRD 6장, BR-05) ---

    @Test
    void 모집_중인_글의_새_마감_시간이_이미_지났으면_모집_완료_마감() throws Exception {
        // 시작은 사흘 뒤, 마감은 1분 전으로 정한다
        change(body(at(Duration.ofMinutes(-1)), "null"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reopened").value(false))
                .andExpect(jsonPath("$.post.status").value("CLOSED"))
                .andExpect(jsonPath("$.post.closedReason").value("DEADLINE"));

        Post saved = reload();
        assertThat(saved.getStatus()).isEqualTo(PostStatus.CLOSED);
        assertThat(saved.getClosedReason()).isEqualTo(ClosedReason.DEADLINE);
    }

    @Test
    void 모집_중인_글의_새_마감_시간이_미래면_모집_중_그대로다() throws Exception {
        change(body(at(Duration.ofDays(1)), "null"))
                .andExpect(jsonPath("$.post.status").value("OPEN"))
                .andExpect(jsonPath("$.reopened").value(false));
    }

    @Test
    void 마감으로_닫힌_글의_마감이_다시_미래가_되고_자리가_남는데_reopen이_없으면_REOPEN_DECISION_REQUIRED() throws Exception {
        closeByDeadline(3);

        assertRejected(change(body(null, "null")), 409, "REOPEN_DECISION_REQUIRED");

        Post saved = reload();
        assertThat(saved.getStatus()).isEqualTo(PostStatus.CLOSED);
        assertThat(saved.getPlace()).isEqualTo("운암동 국민체육센터");
    }

    @Test
    void 자동_마감_전이라도_마감_시간이_지난_글의_마감을_미루면_REOPEN_DECISION_REQUIRED() throws Exception {
        // 저장된 상태는 아직 OPEN이지만 마감 시간이 이미 지났다 (스케줄러가 아직 안 돈 상황)
        sql("update posts set confirmed_count = 3, start_at = ?, end_at = ?, deadline_at = ? where id = ?",
                ts(Duration.ofHours(1)), ts(Duration.ofHours(3)), ts(Duration.ofSeconds(-30)), postId);

        assertRejected(change(body(null, "null")), 409, "REOPEN_DECISION_REQUIRED");

        assertThat(reload().getPlace()).isEqualTo("운암동 국민체육센터");
    }

    @Test
    void reopen이_true면_모집_중으로_돌아가고_reopened가_true다() throws Exception {
        closeByDeadline(3);

        change(body(null, "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reopened").value(true))
                .andExpect(jsonPath("$.post.status").value("OPEN"))
                .andExpect(jsonPath("$.post.closedReason").doesNotExist());

        assertThat(reload().getStatus()).isEqualTo(PostStatus.OPEN);
    }

    @Test
    void reopen이_false면_닫힌_채로_일정만_바뀐다() throws Exception {
        closeByDeadline(3);

        change(body(null, "false"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reopened").value(false))
                .andExpect(jsonPath("$.post.status").value("CLOSED"))
                .andExpect(jsonPath("$.post.closedReason").value("DEADLINE"))
                .andExpect(jsonPath("$.post.place").value("상무시민공원"));
    }

    @Test
    void 마감으로_닫힌_글이_정원이_다_찼으면_재모집_여부를_묻지_않고_닫힌_채로_둔다() throws Exception {
        closeByDeadline(6);

        change(body(null, "null"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reopened").value(false))
                .andExpect(jsonPath("$.post.status").value("CLOSED"));
    }

    @Test
    void 마감으로_닫힌_글의_새_마감도_과거면_재모집_여부를_묻지_않는다() throws Exception {
        closeByDeadline(3);

        change(body(at(Duration.ofMinutes(-5)), "null"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.post.status").value("CLOSED"))
                .andExpect(jsonPath("$.reopened").value(false));
    }

    @Test
    void 정원으로_닫힌_글은_일정을_바꿔도_모집_완료_정원이_유지된다() throws Exception {
        sql("update posts set status = 'CLOSED', closed_reason = 'CAPACITY', confirmed_count = 6 where id = ?", postId);

        change(body(null, "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reopened").value(false))
                .andExpect(jsonPath("$.post.status").value("CLOSED"))
                .andExpect(jsonPath("$.post.closedReason").value("CAPACITY"));
    }

    @Test
    void 재모집이_필요_없는_상태에서_reopen을_보내도_무시한다() throws Exception {
        change(body(null, "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reopened").value(false))
                .andExpect(jsonPath("$.post.status").value("OPEN"));
    }

    // --- 권한과 바꿀 수 없는 글 ---

    @Test
    void 작성자가_아니면_403_NOT_POST_AUTHOR이고_바뀌지_않는다() throws Exception {
        assertRejected(change(body(null, "null"), otherId), 403, "NOT_POST_AUTHOR");

        assertThat(reload().getPlace()).isEqualTo("운암동 국민체육센터");
    }

    @Test
    void 토큰이_없으면_401() throws Exception {
        mvc.perform(patch("/v1/posts/" + postId + "/schedule").contentType(MediaType.APPLICATION_JSON).content(body(null, "null")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void 없는_글이면_404_POST_NOT_FOUND() throws Exception {
        mvc.perform(patch("/v1/posts/" + (postId + 9999) + "/schedule")
                        .header("Authorization", "Bearer " + tokenProvider.issueAccess(authorId).value())
                        .contentType(MediaType.APPLICATION_JSON).content(body(null, "null")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("POST_NOT_FOUND"));
    }

    @Test
    void 모집_취소된_글은_409_POST_NOT_EDITABLE() throws Exception {
        sql("update posts set status = 'CANCELLED' where id = ?", postId);

        assertRejected(change(body(null, "null")), 409, "POST_NOT_EDITABLE");
    }

    @Test
    void 종료된_글은_409_POST_NOT_EDITABLE() throws Exception {
        sql("update posts set status = 'ENDED' where id = ?", postId);

        assertRejected(change(body(null, "null")), 409, "POST_NOT_EDITABLE");
    }

    @Test
    void 종료_시간이_지났으면_자동_종료_전이라도_POST_NOT_EDITABLE() throws Exception {
        sql("update posts set start_at = ?, end_at = ?, deadline_at = ? where id = ?",
                ts(Duration.ofHours(-3)), ts(Duration.ofMinutes(-1)), ts(Duration.ofHours(-3)), postId);

        assertRejected(change(body(null, "null")), 409, "POST_NOT_EDITABLE");
    }

    @Test
    void 남이_취소된_글을_바꾸려_해도_작성자_확인이_먼저라_403이다() throws Exception {
        sql("update posts set status = 'CANCELLED' where id = ?", postId);

        assertRejected(change(body(null, "null"), otherId), 403, "NOT_POST_AUTHOR");
    }

    @Test
    void 필수값이_빠졌거나_형식이_틀리면_400_INVALID_REQUEST() throws Exception {
        assertRejected(change("{}"), 400, "INVALID_REQUEST");
        assertRejected(change(body(null, "null").replace("\"region\": \"12240\"", "\"region\": \"SEOUL\"")), 400, "INVALID_REQUEST");
        assertRejected(change(body(null, "null").replace("\"region\": \"12240\"", "\"region\": \"SEO_GU\"")), 400, "INVALID_REQUEST");
        assertRejected(change(body(null, "null").replace("\"region\": \"12240\"", "\"region\": \"99999\"")), 400, "INVALID_REQUEST");
        assertRejected(change(body(null, "null").replaceFirst("\"startAt\": \"[^\"]*\"", "\"startAt\": \"내일\"")), 400, "INVALID_REQUEST");
        assertRejected(change(body(at(Duration.ofDays(3)), at(Duration.ofDays(3).plusHours(2)), null, " ", "null")), 400, "INVALID_REQUEST");
        assertRejected(change(body(at(Duration.ofDays(3)), at(Duration.ofDays(3).plusHours(2)), null, "가".repeat(101), "null")),
                400, "INVALID_REQUEST");
    }
}
