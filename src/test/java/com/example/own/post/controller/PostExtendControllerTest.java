package com.example.own.post.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.club.domain.ClubJoinType;
import com.example.own.club.domain.ClubRole;
import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.notification.service.NotificationSender;
import com.example.own.participation.domain.Participation;
import com.example.own.participation.repository.ParticipationRepository;
import com.example.own.post.domain.ClosedReason;
import com.example.own.post.domain.JoinScope;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostConditions;
import com.example.own.post.domain.PostStatus;
import com.example.own.post.repository.PostRepository;
import com.example.own.support.ClubRows;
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
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** POST /v1/posts/{postId}/extend (contracts/api/03-posts.md, PRD v2 BR-87). */
@SpringBootTest
@Transactional
class PostExtendControllerTest {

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

    @MockitoBean
    NotificationSender notifications;

    /** 시작은 이틀 뒤, 마감은 하루 뒤 */
    final Instant startAt = Instant.now().truncatedTo(ChronoUnit.SECONDS).plus(Duration.ofDays(2));
    final Instant deadlineAt = startAt.minus(Duration.ofDays(1));

    MockMvc mvc;
    long author;
    long other;
    long postId;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        author = UserRows.insert(jdbc, "셔틀콕");
        other = UserRows.insert(jdbc, "스매시");
        postId = save(null, deadlineAt);
    }

    @Test
    void 마감만_시작_시간까지_미루고_참가자에게_알리지_않는다() throws Exception {
        extend(author, startAt).andExpect(status().isOk())
                .andExpect(jsonPath("$.postId").value(postId))
                .andExpect(jsonPath("$.deadlineAt").value(kst(startAt)))
                .andExpect(jsonPath("$.deadlineCustom").value(true))
                .andExpect(jsonPath("$.startAt").value(kst(startAt)))
                .andExpect(jsonPath("$.status").value("OPEN"));

        assertThat(reload().getDeadlineAt()).isEqualTo(startAt);
        verifyNoInteractions(notifications);
    }

    @Test
    void 마감_시간이_지나_닫힌_글은_자리가_남으면_다시_모집한다() throws Exception {
        closedByDeadline(2);

        extend(author, startAt).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.closedReason").isEmpty());
    }

    @Test
    void 자동_마감_작업이_아직_안_돌았어도_다시_모집한다() throws Exception {
        sql("update posts set deadline_at = ? where id = ?", ts(Duration.ofMinutes(-1)), postId);

        extend(author, startAt).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("OPEN"));
        assertThat(reload().getStatus()).isEqualTo(PostStatus.OPEN);
    }

    @Test
    void 닫힌_뒤에_자리가_없어졌으면_마감만_바뀐다() throws Exception {
        closedByDeadline(6);

        extend(author, startAt).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CLOSED"));
        assertThat(reload().getClosedReason()).isEqualTo(ClosedReason.DEADLINE);
    }

    @Test
    void 지금_마감보다_뒤가_아니거나_이미_지난_시간이면_DEADLINE_NOT_LATER() throws Exception {
        invalid(extend(author, deadlineAt), "DEADLINE_NOT_LATER");
        invalid(extend(author, deadlineAt.minusSeconds(1)), "DEADLINE_NOT_LATER");
        sql("update posts set deadline_at = ? where id = ?", ts(Duration.ofHours(-2)), postId);
        invalid(extend(author, Instant.now().minus(Duration.ofHours(1))), "DEADLINE_NOT_LATER");
    }

    @Test
    void 시작_시간보다_뒤면_DEADLINE_AFTER_START이고_바뀌지_않는다() throws Exception {
        invalid(extend(author, startAt.plusSeconds(1)), "DEADLINE_AFTER_START");

        assertThat(reload().getDeadlineAt()).isEqualTo(deadlineAt);
    }

    @Test
    void 마감_시간을_따로_정하지_않은_글은_미룰_수_없다() throws Exception {
        postId = save(null, null);

        rejected(extend(author, startAt.plusSeconds(60)), 409, "DEADLINE_NOT_EXTENDABLE");
    }

    @ParameterizedTest
    @ValueSource(strings = {"status = 'CLOSED', closed_reason = 'CAPACITY'", "status = 'CANCELLED'", "status = 'ENDED'",
            "start_at = '2026-01-01 00:00:00', deadline_at = '2025-12-31 00:00:00'"})
    void 정원으로_닫혔거나_취소되거나_종료되거나_시작했으면_미룰_수_없다(String change) throws Exception {
        sql("update posts set " + change + " where id = ?", postId);

        rejected(extend(author, startAt), 409, "DEADLINE_NOT_EXTENDABLE");
    }

    @Test
    void 글_관리자만_할_수_있다() throws Exception {
        rejected(extend(other, startAt), 403, "NOT_POST_AUTHOR");
        mvc.perform(post("/v1/posts/{id}/extend", postId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"deadlineAt\": \"" + kst(startAt) + "\"}")).andExpect(status().isUnauthorized());

        long leader = UserRows.insert(jdbc, "클럽장");
        long club = ClubRows.insert(jdbc, "북구셔틀콕", leader, 20, ClubJoinType.INSTANT);
        ClubRows.addMember(jdbc, club, author, ClubRole.STAFF);
        ClubRows.addMember(jdbc, club, other, ClubRole.STAFF);
        postId = save(club, deadlineAt);

        rejected(extend(other, startAt), 403, "NOT_POST_AUTHOR");
        extend(leader, startAt.minusSeconds(60)).andExpect(status().isOk());
        extend(author, startAt).andExpect(status().isOk());
    }

    @Test
    void 없는_글이거나_마감을_보내지_않으면_거절한다() throws Exception {
        rejected(send(author, "{}"), 400, "INVALID_REQUEST");
        postId = 999_999_999L;
        rejected(extend(author, startAt), 404, "POST_NOT_FOUND");
    }

    private long save(Long clubId, Instant deadline) {
        Post post = Post.create(author, "정기 모임", Sport.BADMINTON, null, GwangjuRegions.BUK_GU, "체육관", startAt,
                startAt.plus(Duration.ofHours(2)), deadline, 6, PostConditions.NONE, List.of(), "설명", Instant.now());
        if (clubId != null) {
            post.forClub(clubId, JoinScope.ANYONE);
        }
        post.confirmParticipant(Instant.now());
        long id = posts.saveAndFlush(post).getId();
        participations.saveAndFlush(Participation.confirm(id, other, Instant.now()));
        em.clear();
        return id;
    }

    private void closedByDeadline(int confirmed) {
        sql("update posts set status = 'CLOSED', closed_reason = 'DEADLINE', confirmed_count = ?, deadline_at = ?"
                + " where id = ?", confirmed, ts(Duration.ofMinutes(-1)), postId);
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

    private static Timestamp ts(Duration fromNow) {
        return Timestamp.from(Instant.now().plus(fromNow));
    }

    private static String kst(Instant instant) {
        return OffsetDateTime.ofInstant(instant.truncatedTo(ChronoUnit.SECONDS), ZoneOffset.ofHours(9))
                .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
    }

    private ResultActions extend(long userId, Instant deadline) throws Exception {
        return send(userId, "{\"deadlineAt\": \"" + kst(deadline) + "\"}");
    }

    private ResultActions send(long userId, String json) throws Exception {
        return mvc.perform(post("/v1/posts/{id}/extend", postId).contentType(MediaType.APPLICATION_JSON).content(json)
                .header("Authorization", "Bearer " + tokenProvider.issueAccess(userId).value()));
    }

    private static void invalid(ResultActions result, String reason) throws Exception {
        rejected(result, 400, "INVALID_SCHEDULE");
        result.andExpect(jsonPath("$.details[0].field").value("deadlineAt"))
                .andExpect(jsonPath("$.details[0].reason").value(reason));
    }

    private static void rejected(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }
}
