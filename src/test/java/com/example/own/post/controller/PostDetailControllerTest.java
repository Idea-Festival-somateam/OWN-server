package com.example.own.post.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostConditions;
import com.example.own.post.repository.PostRepository;
import com.example.own.support.GwangjuRegions;
import com.example.own.support.UserRows;
import com.example.own.user.domain.Sport;
import jakarta.persistence.EntityManager;
import java.time.Duration;
import java.time.Instant;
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

/** contracts/api/03-posts.md의 GET /v1/posts/{postId}. DB는 진짜로 저장한다. */
@SpringBootTest
@Transactional
class PostDetailControllerTest {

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
        postId = savePost(null);
    }

    private long savePost(Instant deadlineAt) {
        Instant start = Instant.now().plus(Duration.ofDays(2));
        Post post = Post.create(authorId, "주말 배드민턴 초보 모임", Sport.BADMINTON, null, GwangjuRegions.BUK_GU, "운암동 국민체육센터",
                start, start.plus(Duration.ofHours(2)), deadlineAt, 6, PostConditions.NONE,
                List.of("https://s3.example.com/post/1.jpg", "https://s3.example.com/post/2.jpg"),
                "라켓 빌려드려요.", Instant.now());
        long id = posts.saveAndFlush(post).getId();
        em.clear();
        return id;
    }

    private void setStatus(long id, String status, String closedReason) {
        jdbc.update("update posts set status = ?, closed_reason = ? where id = ?", status, closedReason, id);
        em.clear();
    }

    private ResultActions detail(long id, Long asUser) throws Exception {
        var request = get("/v1/posts/" + id);
        if (asUser != null) {
            request.header("Authorization", "Bearer " + tokenProvider.issueAccess(asUser).value());
        }
        return mvc.perform(request);
    }

    @Test
    void 로그인_없이도_볼_수_있고_계약의_필드를_모두_준다() throws Exception {
        detail(postId, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.postId").value(postId))
                .andExpect(jsonPath("$.title").value("주말 배드민턴 초보 모임"))
                .andExpect(jsonPath("$.sport").value("BADMINTON"))
                .andExpect(jsonPath("$.region").value("12300"))
                .andExpect(jsonPath("$.place").value("운암동 국민체육센터"))
                .andExpect(jsonPath("$.startAt", matchesPattern(".*\\+09:00")))
                .andExpect(jsonPath("$.endAt", matchesPattern(".*\\+09:00")))
                .andExpect(jsonPath("$.deadlineAt", matchesPattern(".*\\+09:00")))
                .andExpect(jsonPath("$.deadlineCustom").value(false))
                .andExpect(jsonPath("$.capacity").value(6))
                .andExpect(jsonPath("$.confirmedCount").value(1))
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.closedReason").doesNotExist())
                .andExpect(jsonPath("$.thumbnailUrl").value("https://s3.example.com/post/1.jpg"))
                .andExpect(jsonPath("$.author.userId").value(authorId))
                .andExpect(jsonPath("$.author.nickname").value("셔틀콕"))
                .andExpect(jsonPath("$.description").value("라켓 빌려드려요."))
                .andExpect(jsonPath("$.imageUrls", hasSize(2)))
                .andExpect(jsonPath("$.participants", hasSize(1)))
                .andExpect(jsonPath("$.participants[0].userId").value(authorId))
                .andExpect(jsonPath("$.participants[0].isAuthor").value(true))
                .andExpect(jsonPath("$.createdAt", matchesPattern(".*\\+09:00")));
    }

    @Test
    void 로그인하지_않았으면_myParticipation은_null이고_chatRoomId도_없다() throws Exception {
        detail(postId, null)
                .andExpect(jsonPath("$.myParticipation").value((Object) null))
                .andExpect(jsonPath("$.chatRoomId").value((Object) null))
                .andExpect(jsonPath("$.joinable.available").value(true))
                .andExpect(jsonPath("$.joinable.reason").value((Object) null));
    }

    @Test
    void 참가하지_않은_회원은_NONE이고_신청할_수_있다() throws Exception {
        detail(postId, otherId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.myParticipation").value("NONE"))
                .andExpect(jsonPath("$.joinable.available").value(true))
                .andExpect(jsonPath("$.chatRoomId").value((Object) null));
    }

    @Test
    void 작성자가_보면_AUTHOR이고_OWN_POST로_신청할_수_없다() throws Exception {
        detail(postId, authorId)
                .andExpect(jsonPath("$.myParticipation").value("AUTHOR"))
                .andExpect(jsonPath("$.joinable.available").value(false))
                .andExpect(jsonPath("$.joinable.reason").value("OWN_POST"));
    }

    @Test
    void 모집_취소된_글도_CANCELLED로_조회되고_신청할_수_없다() throws Exception {
        setStatus(postId, "CANCELLED", null);

        detail(postId, otherId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.joinable.available").value(false))
                .andExpect(jsonPath("$.joinable.reason").value("POST_NOT_OPEN"));
    }

    @Test
    void 정원이_차서_닫힌_글은_closedReason이_CAPACITY이고_신청할_수_없다() throws Exception {
        setStatus(postId, "CLOSED", "CAPACITY");

        detail(postId, otherId)
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.closedReason").value("CAPACITY"))
                .andExpect(jsonPath("$.joinable.reason").value("POST_NOT_OPEN"));
    }

    @Test
    void 종료된_글은_ENDED로_조회된다() throws Exception {
        setStatus(postId, "ENDED", null);

        detail(postId, null).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ENDED"));
    }

    @Test
    void 상태가_모집_중이어도_마감_시간이_지났으면_DEADLINE_PASSED() throws Exception {
        long id = savePost(Instant.now().minusSeconds(60));

        detail(id, otherId)
                // 저장된 상태는 아직 OPEN이지만 응답은 서버 시간 기준으로 마감된 것으로 보인다 (FR-STATE-03)
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.closedReason").value("DEADLINE"))
                .andExpect(jsonPath("$.deadlineCustom").value(true))
                .andExpect(jsonPath("$.joinable.available").value(false))
                .andExpect(jsonPath("$.joinable.reason").value("DEADLINE_PASSED"));
    }

    @Test
    void 없는_글은_404_POST_NOT_FOUND() throws Exception {
        detail(postId + 9999, null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("POST_NOT_FOUND"));
    }

    @Test
    void 삭제된_글은_404_POST_NOT_FOUND() throws Exception {
        posts.deleteById(postId);
        posts.flush();
        em.clear();

        detail(postId, authorId)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("POST_NOT_FOUND"));
    }

    @Test
    void 잘못된_토큰이면_공개_API여도_401() throws Exception {
        mvc.perform(get("/v1/posts/" + postId).header("Authorization", "Bearer not-a-token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void 글_번호가_숫자가_아니면_400_INVALID_REQUEST() throws Exception {
        mvc.perform(get("/v1/posts/abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    void 응답에_회원의_개인정보는_나가지_않는다() throws Exception {
        detail(postId, otherId)
                .andExpect(jsonPath("$.author.email").doesNotExist())
                .andExpect(jsonPath("$.author.birthDate").doesNotExist())
                .andExpect(jsonPath("$.author.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.participants[0].email").doesNotExist())
                .andExpect(jsonPath("$.participants[0].birthDate").doesNotExist());
    }

    // --- 서버 시간으로 다시 판단 (FR-STATE-03, FR-STATE-04) ---

    private void setTimes(long id, Duration start, Duration end, Duration deadline) {
        em.flush();
        jdbc.update("update posts set start_at = ?, end_at = ?, deadline_at = ? where id = ?",
                java.sql.Timestamp.from(Instant.now().plus(start)), java.sql.Timestamp.from(Instant.now().plus(end)),
                java.sql.Timestamp.from(Instant.now().plus(deadline)), id);
        em.clear();
    }

    private String storedStatus(long id) {
        em.flush();
        return jdbc.queryForObject("select status from posts where id = ?", String.class, id);
    }

    @Test
    void 종료_시간이_지났는데_자동_종료_전이면_ENDED로_보이고_닫힌_사유는_없다() throws Exception {
        setTimes(postId, Duration.ofHours(-3), Duration.ofMinutes(-1), Duration.ofHours(-3));

        detail(postId, otherId)
                .andExpect(jsonPath("$.status").value("ENDED"))
                .andExpect(jsonPath("$.closedReason").doesNotExist())
                .andExpect(jsonPath("$.joinable.available").value(false))
                .andExpect(jsonPath("$.joinable.reason").value("POST_NOT_OPEN"));
    }

    @Test
    void 모집_완료인_글도_종료_시간이_지나면_ENDED로_보인다() throws Exception {
        setTimes(postId, Duration.ofHours(-3), Duration.ofMinutes(-1), Duration.ofHours(-3));
        setStatus(postId, "CLOSED", "DEADLINE");

        detail(postId, null)
                .andExpect(jsonPath("$.status").value("ENDED"))
                .andExpect(jsonPath("$.closedReason").doesNotExist());
    }

    @Test
    void 정원으로_닫힌_글은_마감_시간이_지나도_모집_완료_정원으로_보인다() throws Exception {
        setTimes(postId, Duration.ofHours(5), Duration.ofHours(7), Duration.ofMinutes(-1));
        setStatus(postId, "CLOSED", "CAPACITY");

        detail(postId, null)
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.closedReason").value("CAPACITY"));
    }

    @Test
    void 모집_취소된_글은_종료_시간이_지나도_CANCELLED로_보인다() throws Exception {
        setTimes(postId, Duration.ofHours(-3), Duration.ofMinutes(-1), Duration.ofHours(-3));
        setStatus(postId, "CANCELLED", null);

        detail(postId, null).andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    void 조회는_저장된_상태를_바꾸지_않는다() throws Exception {
        setTimes(postId, Duration.ofHours(-3), Duration.ofMinutes(-1), Duration.ofHours(-3));

        detail(postId, null).andExpect(jsonPath("$.status").value("ENDED"));

        assertThat(storedStatus(postId)).isEqualTo("OPEN");
    }

    @Test
    void 마감_시간_전의_모집_중인_글은_그대로_OPEN으로_보인다() throws Exception {
        detail(postId, null).andExpect(jsonPath("$.status").value("OPEN"));
    }

    // --- 참가자와 내 참가 상태, 조건에 따른 신청 가능 여부 ---

    @Autowired
    com.example.own.participation.repository.ParticipationRepository participations;

    private void confirm(long id, long user) {
        participations.saveAndFlush(com.example.own.participation.domain.Participation.confirm(id, user, Instant.now()));
        em.flush();
        jdbc.update("update posts set confirmed_count = confirmed_count + 1 where id = ?", id);
        em.clear();
    }

    @Test
    void 확정_참가자는_작성자_다음에_신청한_순서대로_참가자_목록에_나온다() throws Exception {
        long third = UserRows.insert(jdbc, "세번째");
        confirm(postId, otherId);
        confirm(postId, third);

        detail(postId, null)
                .andExpect(jsonPath("$.confirmedCount").value(3))
                .andExpect(jsonPath("$.participants", hasSize(3)))
                .andExpect(jsonPath("$.participants[0].userId").value(authorId))
                .andExpect(jsonPath("$.participants[0].isAuthor").value(true))
                .andExpect(jsonPath("$.participants[1].userId").value(otherId))
                .andExpect(jsonPath("$.participants[1].nickname").value("스매시"))
                .andExpect(jsonPath("$.participants[1].isAuthor").value(false))
                .andExpect(jsonPath("$.participants[2].userId").value(third));
    }

    @Test
    void 취소한_참가자는_참가자_목록에서_빠진다() throws Exception {
        var cancelled = com.example.own.participation.domain.Participation.confirm(postId, otherId, Instant.now());
        cancelled.cancel(Instant.now());
        participations.saveAndFlush(cancelled);
        em.clear();

        detail(postId, null).andExpect(jsonPath("$.participants", hasSize(1)));
    }

    @Test
    void 확정된_회원이_보면_myParticipation이_CONFIRMED이고_신청_불가지만_이유_코드는_없다() throws Exception {
        confirm(postId, otherId);

        detail(postId, otherId)
                .andExpect(jsonPath("$.myParticipation").value("CONFIRMED"))
                .andExpect(jsonPath("$.joinable.available").value(false))
                .andExpect(jsonPath("$.joinable.reason").value((Object) null));
    }

    @Test
    void 취소했던_회원이_보면_myParticipation이_CANCELLED이고_다시_신청할_수_있다() throws Exception {
        var cancelled = com.example.own.participation.domain.Participation.confirm(postId, otherId, Instant.now());
        cancelled.cancel(Instant.now());
        participations.saveAndFlush(cancelled);
        em.clear();

        detail(postId, otherId)
                .andExpect(jsonPath("$.myParticipation").value("CANCELLED"))
                .andExpect(jsonPath("$.joinable.available").value(true));
    }

    @Test
    void 참가_조건에_안_맞는_회원이_보면_신청_불가_CONDITION_NOT_MET이다() throws Exception {
        // 신청자(UserRows 기본값)는 여성, 2000-01-01생
        em.flush();
        jdbc.update("update posts set required_gender = 'MALE' where id = ?", postId);
        em.clear();

        detail(postId, otherId)
                .andExpect(jsonPath("$.joinable.available").value(false))
                .andExpect(jsonPath("$.joinable.reason").value("CONDITION_NOT_MET"));
        // 로그인하지 않은 사람에게는 조건을 따지지 않는다
        detail(postId, null).andExpect(jsonPath("$.joinable.available").value(true));
    }

    @Test
    void 수준_조건이_있으면_수준을_정하지_않은_회원은_LEVEL_NOT_SET이다() throws Exception {
        em.flush();
        jdbc.update("update posts set level_min = 'BEGINNER' where id = ?", postId);
        em.clear();

        detail(postId, otherId).andExpect(jsonPath("$.joinable.reason").value("LEVEL_NOT_SET"));
    }

    @Test
    void 정원이_찬_글은_CAPACITY_FULL이다() throws Exception {
        em.flush();
        jdbc.update("update posts set confirmed_count = 6 where id = ?", postId);
        em.clear();

        detail(postId, otherId).andExpect(jsonPath("$.joinable.reason").value("CAPACITY_FULL"));
    }

    @Test
    void 작성자와_차단_관계면_어느_쪽이_차단했든_신청_불가_BLOCKED_USER이다() throws Exception {
        long blockedByAuthor = UserRows.insert(jdbc, "차단당한사람");
        block(otherId, authorId);
        block(authorId, blockedByAuthor);

        for (long viewer : new long[] {otherId, blockedByAuthor}) {
            detail(postId, viewer)
                    .andExpect(jsonPath("$.joinable.available").value(false))
                    .andExpect(jsonPath("$.joinable.reason").value("BLOCKED_USER"));
        }
        // 로그인하지 않은 사람에게는 차단을 따지지 않는다
        detail(postId, null).andExpect(jsonPath("$.joinable.available").value(true));
    }

    @Test
    void 이미_확정된_회원은_차단_관계가_돼도_CONFIRMED이고_이유_코드는_없다() throws Exception {
        confirm(postId, otherId);
        block(authorId, otherId);

        detail(postId, otherId)
                .andExpect(jsonPath("$.myParticipation").value("CONFIRMED"))
                .andExpect(jsonPath("$.joinable.available").value(false))
                .andExpect(jsonPath("$.joinable.reason").value((Object) null));
    }

    private void block(long blocker, long blocked) {
        em.flush();
        jdbc.update("insert into blocks (blocker_id, blocked_id, blocked_at) values (?, ?, '2026-12-21 00:00:00')", blocker, blocked);
        em.clear();
    }
}
