package com.example.own.review.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.club.domain.ClubJoinType;
import com.example.own.club.domain.ClubRole;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.moderation.domain.ModerationCategory;
import com.example.own.moderation.service.ContentModerator;
import com.example.own.post.domain.JoinScope;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostConditions;
import com.example.own.post.repository.PostRepository;
import com.example.own.support.ClubRows;
import com.example.own.support.GwangjuRegions;
import com.example.own.support.UserRows;
import com.example.own.user.domain.Level;
import com.example.own.user.domain.Sport;
import com.example.own.user.domain.SportPreference;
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

/** contracts/api/10-game-record.md의 평가, MVP, 댓글, 결과와 02-profile.md의 sportRecords. PRD v2 BR-58~64, BR-70~73. */
@SpringBootTest
@Transactional
class ReviewControllerTest {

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

    /** 걸리지 않는 것이 기본이다 */
    @MockitoBean
    ContentModerator moderator;

    MockMvc mvc;
    long author;
    long mate;
    long guest;
    long absent;
    long member;
    long stranger;
    long clubId;
    long postId;

    @BeforeEach
    void setUp() {
        when(moderator.inspect(anyList())).thenReturn(List.of(List.of()));
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        author = UserRows.insert(jdbc, "작성자");
        mate = UserRows.insert(jdbc, "멤버참가");
        guest = UserRows.insert(jdbc, "외부참가");
        absent = UserRows.insert(jdbc, "노쇼");
        member = UserRows.insert(jdbc, "불참멤버");
        stranger = UserRows.insert(jdbc, "남");
        UserRows.insertSports(jdbc, mate, new SportPreference(Sport.BADMINTON, null, Level.BEGINNER));
        clubId = ClubRows.insert(jdbc, "평가클럽", author, 20, ClubJoinType.INSTANT);
        ClubRows.addMember(jdbc, clubId, mate, ClubRole.MEMBER);
        ClubRows.addMember(jdbc, clubId, member, ClubRole.MEMBER);
        postId = game(Duration.ofHours(1));
    }

    // --- 평가 화면 ---

    @Test
    void 평가할_사람에는_나와_차단_관계인_사람이_없고_OWN_등급은_본인_수준이다() throws Exception {
        sheet(author)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.open").value(true))
                .andExpect(jsonPath("$.targets[*].userId").value(contains((int) mate, (int) guest, (int) absent)))
                .andExpect(jsonPath("$.targets[0].ownLevel").value("BEGINNER"))
                .andExpect(jsonPath("$.targets[1].ownLevel").value(nullValue()))
                .andExpect(jsonPath("$.targets[2].attendance").value("NO_SHOW"));

        block(guest, author);

        sheet(author).andExpect(jsonPath("$.targets[*].userId").value(contains((int) mate, (int) absent)));
    }

    @Test
    void 출석하지_않았거나_기록_전이면_평가할_수_없다() throws Exception {
        rejected(sheet(absent), 403, "NOT_ATTENDED");
        rejected(sheet(member), 403, "NOT_ATTENDED");
        sql("update attendance_sheets set recorded_at = null where post_id = ?", postId);
        rejected(sheet(author), 409, "REVIEW_NOT_OPEN");
        rejected(write(author, mate, "{\"performance\": 5}"), 409, "REVIEW_NOT_OPEN");
    }

    @Test
    void 개인_모집글에는_기록이_없다() throws Exception {
        sql("update posts set club_id = null, join_scope = null where id = ?", postId);

        rejected(sheet(author), 409, "NO_GAME_RECORD");
    }

    // --- 평가 남기기 ---

    @Test
    void 평가를_덮어쓰고_모두_비우면_지운다() throws Exception {
        write(author, mate, "{\"levelComparison\": \"HIGHER\", \"performance\": 5, \"comment\": \"  좋았어요  \"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.review.comment").value("좋았어요"));
        write(author, mate, "{\"performance\": 3}")
                .andExpect(jsonPath("$.review.performance").value(3))
                .andExpect(jsonPath("$.review.comment").value(nullValue()));
        write(author, mate, "{\"comment\": \" \"}").andExpect(jsonPath("$.review").value(nullValue()));
        em.flush();
        assertThat(count("select count(*) from game_reviews")).isZero();
    }

    @Test
    void 평가할_수_없는_대상과_값은_거절한다() throws Exception {
        rejected(write(author, author, "{\"performance\": 5}"), 400, "CANNOT_REVIEW_SELF");
        rejected(write(author, member, "{\"performance\": 5}"), 404, "REVIEW_TARGET_NOT_FOUND");
        rejected(write(author, absent, "{\"performance\": 5}"), 409, "REVIEW_TARGET_ABSENT");
        rejected(write(author, guest, "{\"levelComparison\": \"SAME\"}"), 400, "INVALID_REQUEST");
        rejected(write(author, mate, "{\"performance\": 6}"), 400, "INVALID_REQUEST");
        rejected(write(author, mate, "{\"comment\": \"" + "가".repeat(101) + "\"}"), 400, "INVALID_REQUEST");
        block(mate, author);
        rejected(write(author, mate, "{\"performance\": 5}"), 403, "BLOCKED_USER");
        write(author, absent, "{\"comment\": \"다음엔 와요\"}").andExpect(status().isOk());
    }

    @Test
    void 기한이_지나면_고칠_수_없지만_내_댓글은_지울_수_있다() throws Exception {
        write(author, mate, "{\"performance\": 4, \"comment\": \"좋았어요\"}").andExpect(status().isOk());
        close();

        rejected(write(author, mate, "{\"performance\": 1}"), 409, "REVIEW_DEADLINE_PASSED");
        rejected(vote(author, mate), 409, "REVIEW_DEADLINE_PASSED");
        sheet(author).andExpect(jsonPath("$.open").value(false));
        deleteComment(author, mate).andExpect(status().isNoContent());
        deleteComment(author, mate).andExpect(status().isNoContent());

        results(mate)
                .andExpect(jsonPath("$.participants[1].comments").value(hasSize(0)))
                .andExpect(jsonPath("$.participants[1].performanceAverage").value(4.0));
    }

    @Test
    void 타임아웃_동안_댓글을_새로_쓰거나_고칠_수_없고_점수와_투표와_지우기는_된다() throws Exception {
        write(author, mate, "{\"comment\": \"그 전에 쓴 댓글\"}").andExpect(status().isOk());
        long strikeId = timeout(author);

        rejected(write(author, guest, "{\"performance\": 5, \"comment\": \"새 댓글\"}"), 403, "USER_TIMED_OUT");
        write(author, mate, "{\"comment\": \"고친 댓글\"}")
                .andExpect(jsonPath("$.code").value("USER_TIMED_OUT"))
                .andExpect(jsonPath("$.details[0].field").value("timeoutUntil"))
                .andExpect(jsonPath("$.details[0].reason").value("2099-01-01T09:00:00+09:00"));
        sheet(author).andExpect(jsonPath("$.targets[1].review").value(nullValue()));
        write(author, mate, "{\"performance\": 5, \"comment\": \"그 전에 쓴 댓글\"}").andExpect(status().isOk());
        write(author, guest, "{\"performance\": 5}").andExpect(status().isOk());
        vote(author, mate).andExpect(status().isOk());
        deleteComment(author, mate).andExpect(status().isNoContent());

        sql("""
                insert into timeout_release_requests (strike_id, club_id, user_id, message, status, timeout_until, created_at)
                values (?, ?, ?, '풀어 주세요', 'RELEASED', '2099-01-01 00:00:00', '2026-12-23 00:00:00')
                """, strikeId, clubId, author);
        write(author, guest, "{\"comment\": \"새 댓글\"}").andExpect(status().isOk());
    }

    // --- 댓글 AI 검사 (PRD v2 BR-74~78) ---

    @Test
    void 걸린_댓글은_저장하지_않고_걸린_항목을_알려_주고_횟수에_넣는다() throws Exception {
        when(moderator.inspect(List.of("걸릴 댓글")))
                .thenReturn(List.of(List.of(ModerationCategory.INSULT, ModerationCategory.HATE)));

        write(author, mate, "{\"performance\": 5, \"comment\": \" 걸릴 댓글 \"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CONTENT_FLAGGED"))
                .andExpect(jsonPath("$.details[*].field").value(contains("comment", "comment")))
                .andExpect(jsonPath("$.details[*].reason").value(contains("INSULT", "HATE")));

        em.flush();
        assertThat(count("select count(*) from game_reviews")).isZero();
        assertThat(count("select count(*) from moderation_strikes where user_id = " + author)).isEqualTo(1);
        assertThat(count("select count(*) from flagged_contents where source = 'COMMENT'")).isEqualTo(1);
        close();
        results(mate).andExpect(jsonPath("$.participants[1].comments").value(hasSize(0)));
    }

    @Test
    void AI가_답하지_않으면_댓글을_저장하지_않고_횟수에도_넣지_않는다() throws Exception {
        when(moderator.inspect(anyList())).thenThrow(new BusinessException(ErrorCode.MODERATION_UNAVAILABLE));

        rejected(write(author, mate, "{\"performance\": 5, \"comment\": \"댓글\"}"), 503, "MODERATION_UNAVAILABLE");

        em.flush();
        assertThat(count("select count(*) from game_reviews")).isZero();
        assertThat(count("select count(*) from moderation_strikes")).isZero();
        // 댓글이 없으면 AI가 멈춰도 저장된다
        write(author, mate, "{\"performance\": 5}").andExpect(status().isOk());
    }

    @Test
    void 고친_댓글이_걸리면_전에_쓴_댓글이_그대로_남는다() throws Exception {
        write(author, mate, "{\"comment\": \"처음\"}").andExpect(status().isOk());
        when(moderator.inspect(List.of("고침"))).thenReturn(List.of(List.of(ModerationCategory.SEXUAL)));

        rejected(write(author, mate, "{\"comment\": \"고침\"}"), 400, "CONTENT_FLAGGED");

        sheet(author).andExpect(jsonPath("$.targets[0].review.comment").value("처음"));
    }

    @Test
    void 새로_쓰거나_고친_댓글만_검사하고_저장할_수_없는_요청은_AI에_보내지_않는다() throws Exception {
        write(author, mate, "{\"comment\": \"같은 댓글\"}").andExpect(status().isOk());
        write(author, mate, "{\"performance\": 4, \"comment\": \"같은 댓글\"}").andExpect(status().isOk());
        write(author, mate, "{\"performance\": 4}").andExpect(status().isOk());
        rejected(write(author, author, "{\"comment\": \"나\"}"), 400, "CANNOT_REVIEW_SELF");
        rejected(write(absent, mate, "{\"comment\": \"노쇼\"}"), 403, "NOT_ATTENDED");
        rejected(write(author, absent, "{\"performance\": 1, \"comment\": \"불참\"}"), 409, "REVIEW_TARGET_ABSENT");
        timeout(author);
        rejected(write(author, guest, "{\"comment\": \"타임아웃\"}"), 403, "USER_TIMED_OUT");

        verify(moderator, times(1)).inspect(anyList());
    }

    // --- MVP ---

    @Test
    void MVP_투표는_바꾸고_취소할_수_있고_불참자는_뽑을_수_없다() throws Exception {
        vote(author, mate).andExpect(jsonPath("$.mvpVoteUserId").value(mate));
        vote(author, guest).andExpect(jsonPath("$.mvpVoteUserId").value(guest));
        sheet(author).andExpect(jsonPath("$.mvpVoteUserId").value(guest));
        rejected(vote(author, author), 400, "CANNOT_REVIEW_SELF");
        rejected(vote(author, absent), 409, "REVIEW_TARGET_ABSENT");
        vote(author, null).andExpect(jsonPath("$.mvpVoteUserId").value(nullValue()));
        em.flush();
        assertThat(count("select count(*) from mvp_votes")).isZero();
    }

    // --- 결과 ---

    @Test
    void 기한_전에는_아무것도_보이지_않는다() throws Exception {
        write(author, mate, "{\"performance\": 5}");
        vote(author, mate);

        results(mate)
                .andExpect(jsonPath("$.finalized").value(false))
                .andExpect(jsonPath("$.mvps").value(hasSize(0)))
                .andExpect(jsonPath("$.participants").value(hasSize(0)));
    }

    @Test
    void 결과에는_평균과_개수와_공동_MVP가_있고_쓴_사람은_없다() throws Exception {
        write(author, mate, "{\"levelComparison\": \"HIGHER\", \"performance\": 5, \"comment\": \"하나\"}");
        write(guest, mate, "{\"levelComparison\": \"SAME\", \"performance\": 4, \"comment\": \"가나다\"}");
        write(mate, author, "{\"performance\": 2}");
        vote(author, mate);
        vote(mate, author);
        close();

        results(mate)
                .andExpect(jsonPath("$.finalized").value(true))
                .andExpect(jsonPath("$.mvps[*].userId").value(contains((int) author, (int) mate)))
                .andExpect(jsonPath("$.participants[1].performanceAverage").value(4.5))
                .andExpect(jsonPath("$.participants[1].levelComparison.higher").value(1))
                .andExpect(jsonPath("$.participants[1].levelComparison.same").value(1))
                .andExpect(jsonPath("$.participants[1].comments").value(contains("가나다", "하나")));
        String body = results(mate).andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("reviewer", "voter", "writer", "createdAt");
        sheet(author).andExpect(jsonPath("$.targets[0].reviewerId").doesNotExist());
    }

    @Test
    void 댓글은_클럽_멤버는_모두_보고_클럽_밖_참가자는_자기_것만_본다() throws Exception {
        write(author, mate, "{\"comment\": \"멤버에게\"}");
        write(author, guest, "{\"comment\": \"외부에게\"}");
        close();

        results(member).andExpect(jsonPath("$.participants[1].comments").value(contains("멤버에게")));
        results(guest)
                .andExpect(jsonPath("$.participants[1].comments").value(nullValue()))
                .andExpect(jsonPath("$.participants[2].comments").value(contains("외부에게")));
        rejected(results(stranger), 403, "NOT_CLUB_MEMBER");
    }

    @Test
    void 불참으로_고치면_한_것과_받은_평가를_빼고_되돌리면_돌아온다() throws Exception {
        write(author, mate, "{\"performance\": 5, \"comment\": \"받은 댓글\"}");
        write(mate, author, "{\"performance\": 1, \"comment\": \"쓴 댓글\"}");
        vote(mate, author);
        attendance(mate, "NO_SHOW");
        close();

        results(author)
                .andExpect(jsonPath("$.mvps").value(hasSize(0)))
                .andExpect(jsonPath("$.participants[0].performanceAverage").value(nullValue()))
                .andExpect(jsonPath("$.participants[0].comments").value(hasSize(0)))
                .andExpect(jsonPath("$.participants[1].performanceAverage").value(nullValue()))
                .andExpect(jsonPath("$.participants[1].comments").value(contains("받은 댓글")));

        attendance(mate, "LATE");

        results(author)
                .andExpect(jsonPath("$.participants[0].performanceAverage").value(1.0))
                .andExpect(jsonPath("$.participants[1].performanceAverage").value(5.0));
    }

    @Test
    void 불참인_동안_댓글을_고쳐도_숨은_점수는_남는다() throws Exception {
        write(author, mate, "{\"performance\": 5, \"comment\": \"처음\"}");
        attendance(mate, "NO_SHOW");
        write(author, mate, "{\"comment\": \"고침\"}").andExpect(jsonPath("$.review.performance").value(nullValue()));
        write(author, mate, "{}").andExpect(status().isOk());

        attendance(mate, "PRESENT");

        sheet(author).andExpect(jsonPath("$.targets[0].review.performance").value(5));
    }

    @Test
    void 출석_기록_전에도_결과는_200이고_기한은_null이다() throws Exception {
        sql("update attendance_sheets set recorded_at = null where post_id = ?", postId);
        sql("delete from attendances where post_id = ?", postId);

        results(mate)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.finalized").value(false))
                .andExpect(jsonPath("$.reviewDeadlineAt").value(nullValue()));
    }

    @Test
    void 기타_종목은_영문_대소문자만_다르면_한_줄이다() throws Exception {
        UserRows.insertSports(jdbc, guest, new SportPreference(Sport.OTHER, "Squash", Level.ENTRY));
        sql("update posts set sport = 'OTHER', sport_other = 'squash' where id = ?", postId);
        write(author, guest, "{\"performance\": 4}").andExpect(status().isOk());
        close();

        profile(guest)
                .andExpect(jsonPath("$.sportRecords").value(hasSize(1)))
                .andExpect(jsonPath("$.sportRecords[0].sportOther").value("Squash"))
                .andExpect(jsonPath("$.sportRecords[0].ratedGameCount").value(1));
    }

    @Test
    void 로그인하지_않으면_401이다() throws Exception {
        mvc.perform(get("/v1/posts/" + postId + "/results")).andExpect(status().isUnauthorized());
        mvc.perform(get("/v1/posts/" + postId + "/reviews")).andExpect(status().isUnauthorized());
    }

    // --- 프로필 ---

    @Test
    void 평균은_평가받은_경기가_3번부터_보이고_MVP_횟수는_바로_보인다() throws Exception {
        write(author, mate, "{\"levelComparison\": \"HIGHER\", \"performance\": 5}");
        vote(author, mate);
        profile(mate).andExpect(jsonPath("$.sportRecords[0].mvpCount").value(0));
        close();

        profile(mate)
                .andExpect(jsonPath("$.sportRecords[0].sport").value("BADMINTON"))
                .andExpect(jsonPath("$.sportRecords[0].ownLevel").value("BEGINNER"))
                .andExpect(jsonPath("$.sportRecords[0].ratedGameCount").value(1))
                .andExpect(jsonPath("$.sportRecords[0].performanceAverage").value(nullValue()))
                .andExpect(jsonPath("$.sportRecords[0].levelComparison").value(nullValue()))
                .andExpect(jsonPath("$.sportRecords[0].mvpCount").value(1));

        for (int score : new int[] {4, 4}) {
            postId = game(Duration.ofHours(1));
            write(author, mate, "{\"performance\": " + score + "}");
            close();
        }

        mvc.perform(as(get("/v1/me"), mate))
                .andExpect(jsonPath("$.sportRecords[0].ratedGameCount").value(3))
                .andExpect(jsonPath("$.sportRecords[0].performanceAverage").value(4.3))
                .andExpect(jsonPath("$.sportRecords[0].levelComparison.higher").value(1));
    }

    @Test
    void 반영된_OWN_등급은_본인_수준과_따로_프로필과_평가_화면과_참가_조건에_쓰인다() throws Exception {
        sql("insert into own_levels (user_id, sport, level, recent) values (?, 'BADMINTON', 'ADVANCED', '')", mate);

        sheet(author).andExpect(jsonPath("$.targets[0].ownLevel").value("ADVANCED"));
        profile(mate)
                .andExpect(jsonPath("$.sports[0].level").value("BEGINNER"))
                .andExpect(jsonPath("$.sportRecords[0].ownLevel").value("ADVANCED"));

        sql("""
                update posts set club_id = null, join_scope = null, status = 'OPEN', level_min = 'ADVANCED',
                       level_basis = 'OWN_LEVEL', start_at = ?, end_at = ?, deadline_at = ?
                where id = ?
                """, Timestamp.from(Instant.now().plus(Duration.ofDays(1))),
                Timestamp.from(Instant.now().plus(Duration.ofDays(2))),
                Timestamp.from(Instant.now().plus(Duration.ofDays(1))), postId);
        sql("delete from participations where post_id = ? and user_id = ?", postId, mate);

        mvc.perform(as(get("/v1/posts/" + postId), mate)).andExpect(jsonPath("$.joinable.available").value(true));
        sql("update posts set level_basis = 'SELF' where id = ?", postId);
        mvc.perform(as(get("/v1/posts/" + postId), mate)).andExpect(jsonPath("$.joinable.available").value(false));
    }

    // --- 도우미 ---

    /** 끝난 클럽 경기: 작성자, 멤버, 외부 참가자는 출석, 한 명은 노쇼. 출석은 recordedAgo 전에 기록했다. */
    private long game(Duration recordedAgo) {
        Instant start = Instant.now().minus(Duration.ofHours(5));
        Post post = Post.create(author, "정기 모임", Sport.BADMINTON, null, GwangjuRegions.BUK_GU, "체육관", start,
                start.plus(Duration.ofHours(2)), null, 6, PostConditions.NONE, List.of(), "같이 해요", start)
                .forClub(clubId, JoinScope.ANYONE);
        long id = posts.saveAndFlush(post).getId();
        for (long user : new long[] {mate, guest, absent}) {
            jdbc.update("""
                    insert into participations (post_id, user_id, status, confirmed_user_id, created_at)
                    values (?, ?, 'CONFIRMED', ?, '2026-12-01 00:00:00')
                    """, id, user, user);
        }
        jdbc.update("insert into attendance_sheets (post_id, recorded_at, auto_recorded) values (?, ?, false)",
                id, Timestamp.from(Instant.now().minus(recordedAgo)));
        for (long user : new long[] {author, mate, guest, absent}) {
            jdbc.update("insert into attendances (post_id, user_id, status) values (?, ?, ?)",
                    id, user, user == absent ? "NO_SHOW" : "PRESENT");
        }
        em.clear();
        return id;
    }

    /** 평가 기한을 지나게 한다 */
    private void close() {
        sql("update attendance_sheets set recorded_at = ? where post_id = ?",
                Timestamp.from(Instant.now().minus(Duration.ofHours(49))), postId);
    }

    private void attendance(long userId, String status) {
        sql("update attendances set status = ? where post_id = ? and user_id = ?", status, postId, userId);
    }

    private long timeout(long userId) {
        sql("""
                insert into moderation_strikes (user_id, strike_count, flagged_at, timeout_until)
                values (?, 2, ?, ?)
                """, userId, Timestamp.from(Instant.now()), Timestamp.from(Instant.parse("2099-01-01T00:00:00Z")));
        return jdbc.queryForObject("select max(id) from moderation_strikes", Long.class);
    }

    private void block(long blocker, long blocked) {
        sql("insert into blocks (blocker_id, blocked_id, blocked_at) values (?, ?, '2026-12-01 00:00:00')",
                blocker, blocked);
    }

    private ResultActions sheet(long userId) throws Exception {
        return mvc.perform(as(get("/v1/posts/" + postId + "/reviews"), userId));
    }

    private ResultActions write(long userId, long target, String json) throws Exception {
        return mvc.perform(as(put("/v1/posts/" + postId + "/reviews/" + target), userId)
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions deleteComment(long userId, long target) throws Exception {
        return mvc.perform(as(delete("/v1/posts/" + postId + "/reviews/" + target + "/comment"), userId));
    }

    private ResultActions vote(long userId, Long target) throws Exception {
        return mvc.perform(as(put("/v1/posts/" + postId + "/mvp-vote"), userId)
                .contentType(MediaType.APPLICATION_JSON).content("{\"userId\": " + target + "}"));
    }

    private ResultActions results(long userId) throws Exception {
        return mvc.perform(as(get("/v1/posts/" + postId + "/results"), userId));
    }

    private ResultActions profile(long userId) throws Exception {
        return mvc.perform(get("/v1/users/" + userId));
    }

    private MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, long userId) {
        return request.header("Authorization", "Bearer " + tokenProvider.issueAccess(userId).value());
    }

    private static void rejected(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }

    private void sql(String sql, Object... args) {
        em.flush();
        jdbc.update(sql, args);
        em.clear();
    }

    private int count(String sql) {
        return jdbc.queryForObject(sql, Integer.class);
    }
}
