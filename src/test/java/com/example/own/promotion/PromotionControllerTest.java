package com.example.own.promotion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.club.domain.ClubJoinType;
import com.example.own.club.domain.ClubRole;
import com.example.own.global.claude.ClaudeClient;
import com.example.own.global.claude.ClaudeUnavailableException;
import com.example.own.global.config.ClockConfig;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.moderation.domain.ModerationCategory;
import com.example.own.moderation.service.ContentModerator;
import com.example.own.post.domain.JoinScope;
import com.example.own.post.domain.LevelBasis;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostConditions;
import com.example.own.post.repository.PostRepository;
import com.example.own.support.ClubRows;
import com.example.own.support.GwangjuRegions;
import com.example.own.support.NotificationSettingRows;
import com.example.own.support.UserRows;
import com.example.own.user.domain.Level;
import com.example.own.user.domain.PreferredTime;
import com.example.own.user.domain.Region;
import com.example.own.user.domain.Sport;
import com.example.own.user.domain.SportPreference;
import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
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

/** contracts/api/12-promotion.md의 홍보 상태와 보내기. PRD v2 BR-88~92. */
@SpringBootTest
@Transactional
class PromotionControllerTest {

    private static final String MESSAGE = "배드민턴 치실 분!";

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

    @MockitoBean
    ClaudeClient claude;

    MockMvc mvc;
    long author;
    int sequence;

    @BeforeEach
    void setUp() {
        when(moderator.inspect(anyList())).thenReturn(List.of(List.of()));
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        author = UserRows.insert(jdbc, "작성자");
    }

    // --- 상태 ---

    @Test
    void 개인_모집글의_상태는_네_대상과_받을_수를_준다() throws Exception {
        long postId = personalPost();
        matching();
        follow(matching(), author);
        follow(user(), author);
        club(GwangjuRegions.BUK_GU);

        promotion(author, postId)
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"postId": %d, "autoEnabled": false, "sent": null, "audiences": [
                          {"type": "SIMILAR_CLUBS", "available": true, "expectedCount": 1},
                          {"type": "MATCHING_USERS", "available": true, "expectedCount": 2},
                          {"type": "CLUB_MEMBERS", "available": false, "expectedCount": 0},
                          {"type": "FOLLOWERS", "available": true, "expectedCount": 2}]}
                        """.formatted(postId)));
    }

    @Test
    void 글마다_고를_수_있는_대상이_다르다() throws Exception {
        long clubId = club(GwangjuRegions.BUK_GU, author);

        assertAvailable(clubPost(clubId, JoinScope.ANYONE), true, true, true, true);
        assertAvailable(clubPost(clubId, JoinScope.MEMBERS_ONLY), false, false, true, false);
        assertAvailable(save(newPost(Sport.OTHER, "스쿼시", PostConditions.NONE)), false, false, false, true);
    }

    @Test
    void 모집_중이_아니면_상태는_보이지만_고를_수_있는_대상이_없다() throws Exception {
        long postId = personalPost();
        matching();
        sql("update posts set status = 'CLOSED', closed_reason = 'CAPACITY' where id = ?", postId);

        assertAvailable(postId, false, false, false, false);
        promotion(author, postId).andExpect(jsonPath("$.audiences[1].expectedCount").value(0));
        rejected(send(author, postId, "FOLLOWERS"), 409, "POST_NOT_OPEN");
    }

    @Test
    void 마감_시간이_지났으면_자동_마감_전이라도_보낼_수_없다() throws Exception {
        long postId = personalPost();
        sql("update posts set deadline_at = ? where id = ?", Timestamp.from(Instant.now().minusSeconds(5)), postId);

        rejected(send(author, postId, "FOLLOWERS"), 409, "POST_NOT_OPEN");
        assertAvailable(postId, false, false, false, false);
    }

    // --- 권한 ---

    @Test
    void 개인_모집글은_작성자만_클럽_모집글은_클럽장과_운영진만_홍보한다() throws Exception {
        long leader = user();
        long clubId = club(GwangjuRegions.BUK_GU, leader);
        long staff = member(clubId, ClubRole.STAFF);
        long member = member(clubId, ClubRole.MEMBER);
        ClubRows.addMember(jdbc, clubId, author, ClubRole.MEMBER);
        long personal = personalPost();
        long club = clubPost(clubId, JoinScope.ANYONE);

        rejected(promotion(leader, personal), 403, "NOT_POST_AUTHOR");
        rejected(send(leader, personal, "FOLLOWERS"), 403, "NOT_POST_AUTHOR");
        for (long other : new long[] {member, user(), author}) {
            rejected(promotion(other, club), 403, "NOT_CLUB_STAFF");
            rejected(send(other, club, "CLUB_MEMBERS"), 403, "NOT_CLUB_STAFF");
        }
        rejected(promotion(author, 999_999), 404, "POST_NOT_FOUND");
        rejected(send(author, 999_999, "FOLLOWERS"), 404, "POST_NOT_FOUND");
        promotion(leader, club).andExpect(status().isOk());
        rejected(draft(member, club), 403, "NOT_CLUB_STAFF");
        rejected(auto(member, club, "true"), 403, "NOT_CLUB_STAFF");
        written(MESSAGE);
        draft(staff, club).andExpect(status().isOk());
        auto(staff, club, "true").andExpect(status().isOk());
        send(staff, club, "CLUB_MEMBERS").andExpect(status().isCreated());
        mvc.perform(get("/v1/posts/{id}/promotion", personal)).andExpect(status().isUnauthorized());
    }

    // --- 보내기 ---

    @Test
    void 개인과_클럽에_보내고_받은_수를_저장한다() throws Exception {
        long postId = personalPost();
        long user = matching();
        long leader = user();
        long clubId = club(GwangjuRegions.BUK_GU, leader);
        long staff = member(clubId, ClubRole.STAFF);
        long member = member(clubId, ClubRole.MEMBER);

        send(author, postId, "  " + MESSAGE + "\\n", "SIMILAR_CLUBS", "MATCHING_USERS", "MATCHING_USERS")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.auto").value(false))
                .andExpect(jsonPath("$.message").value(MESSAGE))
                .andExpect(jsonPath("$.aiGenerated").value(false))
                .andExpect(jsonPath("$.userCount").value(1))
                .andExpect(jsonPath("$.clubCount").value(1))
                .andExpect(jsonPath("$.sentAt").isString());

        assertThat(received("PROMOTED_POST")).containsExactly(user);
        assertThat(received("CLUB_PROMOTED")).containsExactlyInAnyOrder(leader, staff).doesNotContain(member);
        em.clear();
        mvc.perform(get("/v1/notifications").header("Authorization", bearer(leader)))
                .andExpect(jsonPath("$.content[0].type").value("CLUB_PROMOTED"))
                .andExpect(jsonPath("$.content[0].body").value(MESSAGE))
                .andExpect(jsonPath("$.content[0].postId").value(postId))
                .andExpect(jsonPath("$.content[0].clubId").value(clubId))
                .andExpect(jsonPath("$.content[0].aiGenerated").value(false));
        promotion(author, postId).andExpect(jsonPath("$.sent.userCount").value(1))
                .andExpect(jsonPath("$.sent.message").value(MESSAGE));
    }

    @Test
    void 한_번_보낸_글은_다른_운영진도_다시_보낼_수_없다() throws Exception {
        long clubId = club(GwangjuRegions.BUK_GU, author);
        long staff = member(clubId, ClubRole.STAFF);
        long postId = clubPost(clubId, JoinScope.ANYONE);
        send(author, postId, "CLUB_MEMBERS").andExpect(status().isCreated());

        rejected(send(staff, postId, "CLUB_MEMBERS"), 409, "PROMOTION_ALREADY_SENT");
    }

    @Test
    void 받을_사람이_없으면_보낸_것으로_치지_않는다() throws Exception {
        long postId = personalPost();

        rejected(send(author, postId, "FOLLOWERS", "SIMILAR_CLUBS"), 409, "PROMOTION_NO_TARGET");
        follow(user(), author);

        send(author, postId, "FOLLOWERS").andExpect(status().isCreated());
    }

    @Test
    void 고를_수_없는_대상이_하나라도_있으면_검사하지_않고_거절한다() throws Exception {
        long postId = personalPost();
        matching();

        rejected(send(author, postId, "MATCHING_USERS", "CLUB_MEMBERS"), 400, "PROMOTION_AUDIENCE_NOT_ALLOWED");
        verify(moderator, never()).inspect(anyList());
    }

    @Test
    void 문구가_걸리면_보내지_않고_횟수에도_넣지_않는다() throws Exception {
        long postId = personalPost();
        matching();
        when(moderator.inspect(List.of(MESSAGE))).thenReturn(List.of(List.of(ModerationCategory.INSULT)));

        rejected(send(author, postId, "MATCHING_USERS"), 400, "CONTENT_FLAGGED")
                .andExpect(jsonPath("$.details[0].field").value("message"))
                .andExpect(jsonPath("$.details[0].reason").value("INSULT"));

        assertThat(count("moderation_strikes")).isZero();
        assertThat(count("promotions")).isZero();
        when(moderator.inspect(anyList())).thenThrow(new BusinessException(ErrorCode.MODERATION_UNAVAILABLE));
        rejected(send(author, postId, "MATCHING_USERS"), 503, "MODERATION_UNAVAILABLE");
        assertThat(received("PROMOTED_POST")).isEmpty();
    }

    @Test
    void 검사하는_동안_모집이_끝나면_보내지_않는다() throws Exception {
        long postId = personalPost();
        matching();
        when(moderator.inspect(anyList())).thenAnswer(call -> {
            sql("update posts set status = 'CLOSED', closed_reason = 'CAPACITY' where id = ?", postId);
            return List.of(List.of());
        });

        rejected(send(author, postId, "MATCHING_USERS"), 409, "POST_NOT_OPEN");
        assertThat(received("PROMOTED_POST")).isEmpty();
    }

    @Test
    void 타임아웃_중에도_홍보할_수_있다() throws Exception {
        long postId = personalPost();
        matching();
        sql("insert into moderation_strikes (user_id, strike_count, flagged_at, timeout_until) values (?, 2, ?, ?)",
                author, Timestamp.from(Instant.now()), Timestamp.from(Instant.now().plus(Duration.ofHours(24))));

        send(author, postId, "MATCHING_USERS").andExpect(status().isCreated());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"audiences\": [], \"message\": \"글\"}",
            "{\"audiences\": [null], \"message\": \"글\"}",
            "{\"audiences\": [\"EVERYONE\"], \"message\": \"글\"}",
            "{\"message\": \"글\"}",
            "{\"audiences\": [\"FOLLOWERS\"]}",
            "{\"audiences\": [\"FOLLOWERS\"], \"message\": \"   \"}"})
    void 형식이_틀리면_INVALID_REQUEST(String body) throws Exception {
        rejected(sendBody(author, personalPost(), body), 400, "INVALID_REQUEST");
    }

    @Test
    void 문구는_200자까지다() throws Exception {
        long postId = personalPost();
        matching();

        rejected(sendMessage(author, postId, "가".repeat(201)), 400, "INVALID_REQUEST");
        sendMessage(author, postId, " " + "가".repeat(200) + " ").andExpect(status().isCreated());
    }

    // --- 받을 개인 ---

    @Test
    void 받을_수_없는_사람은_뺀다() throws Exception {
        long leader = user();
        long clubId = club(GwangjuRegions.BUK_GU, leader);
        ClubRows.addMember(jdbc, clubId, author, ClubRole.STAFF);
        long postId = save(newPost(Sport.BADMINTON, null,
                new PostConditions(Level.BEGINNER, null, null, null, null, LevelBasis.SELF, null))
                .forClub(clubId, JoinScope.ANYONE));
        long ok = matching();
        matching(GwangjuRegions.NAM_GU, Sport.BADMINTON, Level.BEGINNER);
        matching(GwangjuRegions.BUK_GU, Sport.SOCCER, Level.BEGINNER);
        matching(GwangjuRegions.BUK_GU, Sport.BADMINTON, Level.ENTRY);
        prefer(leader, GwangjuRegions.BUK_GU, Sport.BADMINTON, Level.BEGINNER);
        prefer(author, GwangjuRegions.BUK_GU, Sport.BADMINTON, Level.BEGINNER);
        long joined = matching();
        sql("""
                insert into participations (post_id, user_id, status, confirmed_user_id, created_at)
                values (?, ?, 'CONFIRMED', ?, '2026-12-01 00:00:00')""", postId, joined, joined);
        sql("insert into club_kicked_members (club_id, user_id, kicked_at) values (?, ?, ?)", clubId,
                matching(), Timestamp.from(Instant.now()));
        block(matching(), author);
        block(leader, matching());
        NotificationSettingRows.insert(jdbc, matching(), true, "promoted_post");
        long full = matching();
        promotedToday(full, 3);
        long two = matching();
        promotedToday(two, 2);
        long yesterday = matching();
        promoted(yesterday, 3, startOfToday().minusSeconds(1));
        sql("delete from notifications where user_id = ?", ok);

        // 작성자가 아닌 클럽장이 보낸다. 작성자도 받지 않는다
        send(leader, postId, "MATCHING_USERS").andExpect(status().isCreated())
                .andExpect(jsonPath("$.userCount").value(3));

        assertThat(receivedBy(postId)).containsExactlyInAnyOrder(ok, two, yesterday);
    }

    @Test
    void 점수가_높은_순_출석률이_높은_순으로_30명까지_한_번씩만_보낸다() throws Exception {
        long postId = personalPost();
        List<Long> low = new ArrayList<>();
        for (int i = 0; i < 29; i++) {
            low.add(matching());
        }
        long late = matching();
        long punctual = matching();
        attended(late, 10, 5);
        attended(punctual, 10, 0);
        long best = matching();
        UserRows.insertPreferredTimes(jdbc, best, PreferredTime.values());
        for (long userId : new long[] {best, punctual, low.getFirst()}) {
            follow(userId, author);
        }

        promotion(author, postId).andExpect(jsonPath("$.audiences[1].expectedCount").value(30));
        send(author, postId, "MATCHING_USERS", "FOLLOWERS").andExpect(jsonPath("$.userCount").value(30));

        List<Long> expected = new ArrayList<>(List.of(best, punctual, late));
        expected.addAll(low.subList(0, 27));
        assertThat(receivedBy(postId)).containsExactlyElementsOf(expected);
    }

    @Test
    void 멤버만_글은_아직_참가하지_않은_클럽_멤버에게만_보낸다() throws Exception {
        long clubId = club(GwangjuRegions.BUK_GU, author);
        long member = member(clubId, ClubRole.MEMBER);
        matching();
        long postId = clubPost(clubId, JoinScope.MEMBERS_ONLY);

        rejected(send(author, postId, "CLUB_MEMBERS", "FOLLOWERS"), 400, "PROMOTION_AUDIENCE_NOT_ALLOWED");
        send(author, postId, "CLUB_MEMBERS").andExpect(status().isCreated());

        assertThat(receivedBy(postId)).containsExactly(member);
    }

    @Test
    void 팔로워는_작성자가_아니라_보내는_사람의_팔로워다() throws Exception {
        long leader = user();
        long clubId = club(GwangjuRegions.BUK_GU, leader);
        ClubRows.addMember(jdbc, clubId, author, ClubRole.STAFF);
        long postId = clubPost(clubId, JoinScope.ANYONE);
        follow(user(), author);
        long follower = user();
        follow(follower, leader);

        send(leader, postId, "FOLLOWERS").andExpect(status().isCreated());

        assertThat(receivedBy(postId)).containsExactly(follower);
    }

    @Test
    void 기타_종목은_이름까지_같은_수준으로_조건을_본다() throws Exception {
        long postId = save(newPost(Sport.OTHER, "스쿼시",
                new PostConditions(Level.BEGINNER, null, null, null, null, LevelBasis.SELF, null)));
        long squash = user();
        UserRows.insertSports(jdbc, squash, new SportPreference(Sport.OTHER, "프리스비", Level.ENTRY),
                new SportPreference(Sport.OTHER, " 스쿼시", Level.ADVANCED));
        long frisbee = user();
        UserRows.insertSports(jdbc, frisbee, new SportPreference(Sport.OTHER, "프리스비", Level.ADVANCED));
        follow(squash, author);
        follow(frisbee, author);

        send(author, postId, "FOLLOWERS").andExpect(status().isCreated());

        assertThat(receivedBy(postId)).containsExactly(squash);
    }

    // --- 받을 클럽 ---

    @Test
    void 클럽은_연합_같은_구_같은_시도_순으로_10개까지다() throws Exception {
        long own = club(GwangjuRegions.BUK_GU, author);
        long postId = clubPost(own, JoinScope.ANYONE);
        List<Long> sameSido = clubs(3, GwangjuRegions.NAM_GU);
        List<Long> sameGu = clubs(8, GwangjuRegions.BUK_GU);
        club(Region.of("11680"));
        long allied = club(Region.of("11680"));
        ally(own, allied);
        long soccer = club(GwangjuRegions.BUK_GU);
        sql("update clubs set sport = 'SOCCER' where id = ?", soccer);
        ally(own, soccer);

        send(author, postId, "SIMILAR_CLUBS").andExpect(jsonPath("$.clubCount").value(10));

        List<Long> expected = new ArrayList<>(List.of(allied));
        expected.addAll(sameGu);
        expected.add(sameSido.getFirst());
        assertThat(jdbc.queryForList("select club_id from notifications where type = 'CLUB_PROMOTED' order by id",
                Long.class)).containsExactlyElementsOf(expected);
    }

    @Test
    void 받을_운영진이_없는_클럽은_세지_않는다() throws Exception {
        long postId = personalPost();
        long blocked = user();
        club(GwangjuRegions.BUK_GU, blocked);
        block(blocked, author);
        long off = user();
        club(GwangjuRegions.BUK_GU, off);
        NotificationSettingRows.insert(jdbc, off, true, "club_promotion");
        long leader = user();
        club(GwangjuRegions.BUK_GU, leader);
        // 하루 3개는 클럽 홍보에 적용하지 않는다
        promotedToday(leader, 3);

        send(author, postId, "SIMILAR_CLUBS").andExpect(jsonPath("$.clubCount").value(1))
                .andExpect(jsonPath("$.userCount").value(0));

        assertThat(received("CLUB_PROMOTED")).containsExactly(leader);
    }

    // --- 초안 ---

    @Test
    void 초안을_그대로_보내면_검사하지_않고_AI가_쓴_문구로_남긴다() throws Exception {
        long postId = personalPost();
        long user = matching();
        written("AI가 쓴 첫 문구");
        draft(author, postId).andExpect(status().isOk())
                .andExpect(content().json("{\"message\": \"AI가 쓴 첫 문구\", \"aiGenerated\": true}"));
        written(MESSAGE);
        draft(author, postId).andExpect(jsonPath("$.message").value(MESSAGE));

        send(author, postId, " " + MESSAGE + " ", "MATCHING_USERS").andExpect(status().isCreated())
                .andExpect(jsonPath("$.aiGenerated").value(true));

        verify(moderator, never()).inspect(anyList());
        assertThat(jdbc.queryForObject("select ai_generated from notifications where user_id = ?", Boolean.class,
                user)).isTrue();
        rejected(draft(author, postId), 409, "PROMOTION_ALREADY_SENT");
    }

    @Test
    void 고친_문구나_마지막이_아닌_초안은_검사하고_AI가_썼다고_하지_않는다() throws Exception {
        long postId = personalPost();
        matching();
        written("AI가 쓴 첫 문구");
        draft(author, postId);
        written("AI가 쓴 둘째 문구");
        draft(author, postId);

        send(author, postId, "AI가 쓴 첫 문구", "MATCHING_USERS").andExpect(jsonPath("$.aiGenerated").value(false));

        verify(moderator).inspect(List.of("AI가 쓴 첫 문구"));
    }

    @Test
    void AI가_쓰지_못하면_정해진_문구를_주고_그대로_보내도_AI가_썼다고_하지_않는다() throws Exception {
        long postId = personalPost();
        matching();
        when(claude.ask(anyString(), anyString(), any(), any())).thenThrow(new ClaudeUnavailableException("장애"));

        String body = draft(author, postId).andExpect(status().isOk())
                .andExpect(jsonPath("$.aiGenerated").value(false))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        String message = JsonPath.read(body, "$.message");

        assertThat(message).contains("배드민턴", "체육관", "5자리");
        send(author, postId, message, "MATCHING_USERS").andExpect(jsonPath("$.aiGenerated").value(false));
        verify(moderator, never()).inspect(anyList());
    }

    @Test
    void 초안을_쓰는_동안_모집이_끝나면_기억하지_않는다() throws Exception {
        long postId = personalPost();
        when(claude.ask(anyString(), anyString(), any(), any())).thenAnswer(call -> {
            sql("update posts set status = 'CLOSED', closed_reason = 'CAPACITY' where id = ?", postId);
            throw new ClaudeUnavailableException("장애");
        });

        rejected(draft(author, postId), 409, "POST_NOT_OPEN");
        assertThat(count("promotion_plans")).isZero();
    }

    @Test
    void 초안은_홍보_담당만_모집_중인_글에서_받는다() throws Exception {
        long postId = personalPost();

        rejected(draft(user(), postId), 403, "NOT_POST_AUTHOR");
        rejected(draft(author, 999_999), 404, "POST_NOT_FOUND");
        sql("update posts set status = 'CLOSED', closed_reason = 'CAPACITY' where id = ?", postId);
        rejected(draft(author, postId), 409, "POST_NOT_OPEN");
        verify(claude, never()).ask(anyString(), anyString(), any(), any());
    }

    // --- 자동 홍보 ---

    @Test
    void 자동_홍보를_켜고_끈다() throws Exception {
        long postId = personalPost();

        auto(author, postId, "true").andExpect(status().isOk()).andExpect(jsonPath("$.autoEnabled").value(true))
                .andExpect(jsonPath("$.audiences.length()").value(4));
        promotion(author, postId).andExpect(jsonPath("$.autoEnabled").value(true));
        auto(author, postId, "false").andExpect(jsonPath("$.autoEnabled").value(false));

        rejected(auto(author, postId, "null"), 400, "INVALID_REQUEST");
        rejected(auto(user(), postId, "true"), 403, "NOT_POST_AUTHOR");
        rejected(auto(author, 999_999, "true"), 404, "POST_NOT_FOUND");
    }

    @Test
    void 모집_중이_아니거나_이미_보낸_글은_켤_수_없지만_끄는_것은_언제나_된다() throws Exception {
        long sent = personalPost();
        matching();
        send(author, sent, "MATCHING_USERS").andExpect(status().isCreated());
        long closed = personalPost();
        sql("update posts set status = 'CLOSED', closed_reason = 'CAPACITY' where id = ?", closed);

        rejected(auto(author, sent, "true"), 409, "PROMOTION_ALREADY_SENT");
        rejected(auto(author, closed, "true"), 409, "POST_NOT_OPEN");
        auto(author, sent, "false").andExpect(status().isOk());
        auto(author, closed, "false").andExpect(status().isOk());
    }

    @Test
    void 모집글을_지우면_홍보_기록도_지운다() throws Exception {
        long postId = personalPost();
        matching();
        written(MESSAGE);
        draft(author, postId).andExpect(status().isOk());
        send(author, postId, "MATCHING_USERS").andExpect(status().isCreated());

        mvc.perform(delete("/v1/posts/{id}", postId).header("Authorization", bearer(author)))
                .andExpect(status().isNoContent());

        assertThat(count("promotions")).isZero();
        assertThat(count("promotion_plans")).isZero();
    }

    // --- 준비 ---

    private Post newPost(Sport sport, String sportOther, PostConditions conditions) {
        Instant start = Instant.now().plus(Duration.ofDays(3));
        return Post.create(author, "정기 모임", sport, sportOther, GwangjuRegions.BUK_GU, "체육관", start,
                start.plus(Duration.ofHours(2)), null, 6, conditions, List.of(), "같이 해요", Instant.now());
    }

    private long save(Post post) {
        return posts.saveAndFlush(post).getId();
    }

    private long personalPost() {
        return save(newPost(Sport.BADMINTON, null, PostConditions.NONE));
    }

    private long clubPost(long clubId, JoinScope scope) {
        return save(newPost(Sport.BADMINTON, null, PostConditions.NONE).forClub(clubId, scope));
    }

    private long user() {
        return UserRows.insert(jdbc, "회원" + ++sequence);
    }

    /** 북구, 배드민턴 초급 */
    private long matching() {
        return matching(GwangjuRegions.BUK_GU, Sport.BADMINTON, Level.BEGINNER);
    }

    private long matching(Region region, Sport sport, Level level) {
        long userId = user();
        prefer(userId, region, sport, level);
        return userId;
    }

    private void prefer(long userId, Region region, Sport sport, Level level) {
        UserRows.insertRegions(jdbc, userId, region);
        UserRows.insertSports(jdbc, userId, new SportPreference(sport, null, level));
    }

    private long club(Region region) {
        return club(region, user());
    }

    private long club(Region region, long leaderId) {
        long clubId = ClubRows.insert(jdbc, "클럽" + ++sequence, leaderId, 20, ClubJoinType.INSTANT);
        jdbc.update("update clubs set region = ? where id = ?", region.code(), clubId);
        return clubId;
    }

    private List<Long> clubs(int count, Region region) {
        List<Long> ids = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            ids.add(club(region));
        }
        return ids;
    }

    private long member(long clubId, ClubRole role) {
        long userId = user();
        ClubRows.addMember(jdbc, clubId, userId, role);
        return userId;
    }

    private void ally(long a, long b) {
        sql("insert into club_alliances (club_a_id, club_b_id, allied_at) values (?, ?, '2026-12-01 00:00:00')",
                Math.min(a, b), Math.max(a, b));
    }

    private void follow(long follower, long followee) {
        sql("insert into follows (follower_id, followee_id, followed_at) values (?, ?, '2026-12-01 00:00:00')",
                follower, followee);
    }

    private void block(long blocker, long blocked) {
        sql("insert into blocks (blocker_id, blocked_id, blocked_at) values (?, ?, '2026-12-01 00:00:00')", blocker,
                blocked);
    }

    /** 끝난 모임 records개의 출석 기록. 그중 noShows개는 노쇼다 */
    private void attended(long userId, int records, int noShows) {
        for (int i = 0; i < records; i++) {
            Post past = newPost(Sport.BADMINTON, null, PostConditions.NONE);
            long postId = save(past);
            sql("insert into attendances (post_id, user_id, status) values (?, ?, ?)", postId, userId,
                    i < noShows ? "NO_SHOW" : "PRESENT");
        }
    }

    private static Instant startOfToday() {
        return LocalDate.now(ClockConfig.SEOUL).atStartOfDay(ClockConfig.SEOUL).toInstant();
    }

    private void promotedToday(long userId, int count) {
        promoted(userId, count, startOfToday());
    }

    private void promoted(long userId, int count, Instant at) {
        for (int i = 0; i < count; i++) {
            sql("""
                    insert into notifications (user_id, type, title, body, post_id, is_read, ai_generated, created_at)
                    values (?, 'PROMOTED_POST', '제목', '본문', 999999, false, false, ?)""", userId, Timestamp.from(at));
        }
    }

    private void assertAvailable(long postId, boolean... available) throws Exception {
        ResultActions result = promotion(author, postId).andExpect(status().isOk());
        for (int i = 0; i < available.length; i++) {
            result.andExpect(jsonPath("$.audiences[%d].available".formatted(i)).value(available[i]));
        }
    }

    private List<Long> received(String type) {
        return jdbc.queryForList("select user_id from notifications where type = ? order by id", Long.class, type);
    }

    private List<Long> receivedBy(long postId) {
        return jdbc.queryForList(
                "select user_id from notifications where type = 'PROMOTED_POST' and post_id = ? order by id",
                Long.class, postId);
    }

    private int count(String table) {
        em.flush();
        return jdbc.queryForObject("select count(*) from " + table, Integer.class);
    }

    private void sql(String sql, Object... args) {
        jdbc.update(sql, args);
        em.clear();
    }

    private ResultActions promotion(long userId, long postId) throws Exception {
        em.flush();
        em.clear();
        return mvc.perform(get("/v1/posts/{id}/promotion", postId).header("Authorization", bearer(userId)));
    }

    private ResultActions send(long userId, long postId, String... audiences) throws Exception {
        String message = MESSAGE;
        List<String> types = new ArrayList<>(List.of(audiences));
        if (!types.getFirst().matches("[A-Z_]+")) {
            message = types.removeFirst();
        }
        return sendBody(userId, postId, "{\"audiences\": [\"" + String.join("\",\"", types) + "\"], \"message\": \""
                + message + "\"}");
    }

    private ResultActions sendMessage(long userId, long postId, String message) throws Exception {
        return send(userId, postId, message, "MATCHING_USERS");
    }

    private ResultActions sendBody(long userId, long postId, String body) throws Exception {
        em.flush();
        em.clear();
        ResultActions result = mvc.perform(post("/v1/posts/{id}/promotion", postId)
                .header("Authorization", bearer(userId)).contentType(MediaType.APPLICATION_JSON).content(body));
        em.flush();
        return result;
    }

    /** AI가 이 문구를 쓴다 */
    private void written(String message) {
        doAnswer(call -> {
            Class<?> type = call.getArgument(2);
            var constructor = type.getDeclaredConstructor(String.class);
            constructor.setAccessible(true);
            return constructor.newInstance(message);
        }).when(claude).ask(anyString(), anyString(), any(), any());
    }

    private ResultActions draft(long userId, long postId) throws Exception {
        em.flush();
        em.clear();
        return mvc.perform(post("/v1/posts/{id}/promotion/draft", postId).header("Authorization", bearer(userId)));
    }

    private ResultActions auto(long userId, long postId, String enabled) throws Exception {
        em.flush();
        em.clear();
        return mvc.perform(put("/v1/posts/{id}/promotion/auto", postId).header("Authorization", bearer(userId))
                .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\": " + enabled + "}"));
    }

    private static ResultActions rejected(ResultActions result, int status, String code) throws Exception {
        return result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }

    private String bearer(long userId) {
        return "Bearer " + tokenProvider.issueAccess(userId).value();
    }
}
