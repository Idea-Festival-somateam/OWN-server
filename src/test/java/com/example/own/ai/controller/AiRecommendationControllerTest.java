package com.example.own.ai.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.ai.service.AiRecommender;
import com.example.own.global.config.ClockConfig;
import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostConditions;
import com.example.own.post.repository.PostRepository;
import com.example.own.support.GwangjuRegions;
import com.example.own.support.UserRows;
import com.example.own.user.domain.Level;
import com.example.own.user.domain.Region;
import com.example.own.user.domain.Sport;
import com.example.own.user.domain.SportPreference;
import jakarta.persistence.EntityManager;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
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

/** POST /v1/ai/recommendations (FR-AI-01, BR-24). AI는 가짜(AiRecommender)로 바꾼다. */
@SpringBootTest
@Transactional
class AiRecommendationControllerTest {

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

    @MockitoBean
    AiRecommender recommender;

    MockMvc mvc;
    long me;
    long host;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        me = UserRows.insert(jdbc, "나");
        host = UserRows.insert(jdbc, "주최자");
        UserRows.insertSports(jdbc, me, new SportPreference(Sport.BADMINTON, null, Level.BEGINNER));
    }

    private static Instant kst(int daysAhead) {
        return ZonedDateTime.now(ClockConfig.SEOUL).plusDays(daysAhead).withHour(10).withMinute(0).withSecond(0)
                .withNano(0).toInstant();
    }

    private long save(long author, Sport sport, String sportOther, int daysAhead, PostConditions conditions) {
        return save(author, sport, sportOther, daysAhead, conditions, GwangjuRegions.BUK_GU);
    }

    private long save(long author, Sport sport, String sportOther, int daysAhead, PostConditions conditions, Region region) {
        Instant start = kst(daysAhead);
        Post post = Post.create(author, "글" + daysAhead, sport, sportOther, region, "장소", start,
                start.plus(Duration.ofHours(2)), null, 6, conditions, List.of(), "설명", Instant.now());
        long id = posts.saveAndFlush(post).getId();
        em.clear();
        return id;
    }

    private long save(int daysAhead) {
        return save(host, Sport.BADMINTON, null, daysAhead, PostConditions.NONE);
    }

    private long saveIn(Region region, int daysAhead) {
        return save(host, Sport.BADMINTON, null, daysAhead, PostConditions.NONE, region);
    }

    private ResultActions ask(String message) throws Exception {
        return ask("{\"message\":\"" + message + "\"}", me);
    }

    private ResultActions ask(String json, long userId) throws Exception {
        return mvc.perform(post("/v1/ai/recommendations")
                .header("Authorization", "Bearer " + tokenProvider.issueAccess(userId).value())
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    @SuppressWarnings("unchecked")
    private List<AiRecommender.Candidate> sentCandidates() {
        ArgumentCaptor<List<AiRecommender.Candidate>> captor = ArgumentCaptor.forClass(List.class);
        verify(recommender).choose(any(), captor.capture());
        return captor.getValue();
    }

    private void claudePicks(String reply, AiRecommender.Pick... picks) {
        when(recommender.choose(any(), any())).thenReturn(new AiRecommender.Selection(reply, List.of(picks)));
    }

    // --- 후보 (1차 필터) ---

    @Test
    void 모집_중인_글을_일정이_가까운_순으로_AI에_넘기고_고른_글을_이유와_함께_준다() throws Exception {
        long later = save(9);
        long sooner = save(3);
        claudePicks("이번 주 모임이에요.", new AiRecommender.Pick(sooner, "곧 시작해요."));

        ask("이번 주에 할 운동 추천해줘").andExpect(status().isOk())
                .andExpect(jsonPath("$.reply").value("이번 주 모임이에요."))
                .andExpect(jsonPath("$.recommendations", hasSize(1)))
                .andExpect(jsonPath("$.recommendations[0].reason").value("곧 시작해요."))
                .andExpect(jsonPath("$.recommendations[0].post.postId").value(sooner))
                .andExpect(jsonPath("$.recommendations[0].post.title").value("글3"));

        assertThat(sentCandidates()).extracting(AiRecommender.Candidate::postId).containsExactly(sooner, later);
        ArgumentCaptor<String> message = ArgumentCaptor.forClass(String.class);
        verify(recommender).choose(message.capture(), any());
        assertThat(message.getValue()).isEqualTo("이번 주에 할 운동 추천해줘");
    }

    @Test
    void 후보는_최대_20개이고_일정이_가까운_순이다() throws Exception {
        for (int day = 2; day < 27; day++) {
            save(day);
        }
        claudePicks("답");

        ask("추천").andExpect(status().isOk());

        List<AiRecommender.Candidate> sent = sentCandidates();
        assertThat(sent).hasSize(20);
        assertThat(sent).extracting(AiRecommender.Candidate::startAt).isSorted();
        assertThat(sent.getFirst().title()).isEqualTo("글2");
        assertThat(sent.getLast().title()).isEqualTo("글21");
    }

    @Test
    void 종목이_기타인_글도_후보다() throws Exception {
        long other = save(host, Sport.OTHER, "펜싱", 3, PostConditions.NONE);
        claudePicks("답");

        ask("추천").andExpect(status().isOk());

        assertThat(sentCandidates()).extracting(AiRecommender.Candidate::postId).containsExactly(other);
    }

    @Test
    void 활동_지역이_없으면_관심_종목과_달라도_전국_글이_후보다() throws Exception {
        long tennis = save(host, Sport.TENNIS, null, 3, PostConditions.NONE);
        claudePicks("답");

        ask("추천").andExpect(status().isOk());

        assertThat(sentCandidates()).extracting(AiRecommender.Candidate::postId).containsExactly(tennis);
    }

    @Test
    void 활동_지역_글을_먼저_넣고_모자라면_다른_지역_글을_일정이_가까운_순으로_채운다() throws Exception {
        UserRows.insertRegions(jdbc, me, GwangjuRegions.BUK_GU, Region.of("11680"));
        long seoulOther = saveIn(Region.of("11650"), 2);
        long gangnam = saveIn(Region.of("11680"), 7);
        long buk = saveIn(GwangjuRegions.BUK_GU, 5);
        long busanBuk = saveIn(Region.of("26320"), 3);
        claudePicks("답");

        ask("추천").andExpect(status().isOk());

        assertThat(sentCandidates()).extracting(AiRecommender.Candidate::postId)
                .containsExactly(buk, gangnam, seoulOther, busanBuk);
    }

    @Test
    void 활동_지역_글이_20개를_채우면_다른_지역_글은_후보에_없다() throws Exception {
        UserRows.insertRegions(jdbc, me, GwangjuRegions.BUK_GU);
        saveIn(Region.of("11680"), 1);
        for (int day = 2; day < 23; day++) {
            saveIn(GwangjuRegions.BUK_GU, day);
        }
        claudePicks("답");

        ask("추천").andExpect(status().isOk());

        List<AiRecommender.Candidate> sent = sentCandidates();
        assertThat(sent).hasSize(20);
        assertThat(sent).extracting(candidate -> candidate.region().code()).containsOnly("12300");
        assertThat(sent).extracting(AiRecommender.Candidate::startAt).isSorted();
    }

    @Test
    void 활동_지역에서_참가할_수_없는_글은_건너뛰고_다른_지역_글로_채운다() throws Exception {
        UserRows.insertRegions(jdbc, me, GwangjuRegions.BUK_GU);
        // 내 배드민턴 수준은 초급. 중급 이상만 받는 글과 내가 쓴 글은 활동 지역 안이어도 후보가 아니다
        save(host, Sport.BADMINTON, null, 2, new PostConditions(Level.INTERMEDIATE, Level.ADVANCED, null, null, null, null),
                GwangjuRegions.BUK_GU);
        save(me, Sport.BADMINTON, null, 3, PostConditions.NONE, GwangjuRegions.BUK_GU);
        long seoul = saveIn(Region.of("11680"), 4);
        claudePicks("답");

        ask("추천").andExpect(status().isOk());

        assertThat(sentCandidates()).extracting(AiRecommender.Candidate::postId).containsExactly(seoul);
    }

    @Test
    void 내가_쓴_글과_모집_중이_아닌_글은_후보가_아니다() throws Exception {
        long ok = save(3);
        save(me, Sport.BADMINTON, null, 4, PostConditions.NONE);
        long closed = save(5);
        long cancelled = save(6);
        long pastDeadline = save(7);
        jdbc.update("update posts set status = 'CLOSED', closed_reason = 'CAPACITY' where id = ?", closed);
        jdbc.update("update posts set status = 'CANCELLED' where id = ?", cancelled);
        jdbc.update("update posts set deadline_at = ? where id = ?", Timestamp.from(Instant.now().minusSeconds(60)),
                pastDeadline);
        em.clear();
        claudePicks("답");

        ask("추천").andExpect(status().isOk());

        assertThat(sentCandidates()).extracting(AiRecommender.Candidate::postId).containsExactly(ok);
    }

    @Test
    void 차단_관계인_사람의_글은_어느_쪽이_차단했든_후보가_아니다() throws Exception {
        long blockedByMe = UserRows.insert(jdbc, "차단한사람");
        long blockedMe = UserRows.insert(jdbc, "나를차단");
        jdbc.update("insert into blocks (blocked_at, blocked_id, blocker_id) values (now(), ?, ?)", blockedByMe, me);
        jdbc.update("insert into blocks (blocked_at, blocked_id, blocker_id) values (now(), ?, ?)", me, blockedMe);
        save(blockedByMe, Sport.BADMINTON, null, 3, PostConditions.NONE);
        save(blockedMe, Sport.BADMINTON, null, 4, PostConditions.NONE);
        long ok = save(5);
        claudePicks("답");

        ask("추천").andExpect(status().isOk());

        assertThat(sentCandidates()).extracting(AiRecommender.Candidate::postId).containsExactly(ok);
    }

    @Test
    void 내가_참가할_수_없는_글은_후보가_아니다() throws Exception {
        // 수준: 내 배드민턴 수준은 초급. 중급 이상만 받는 글은 뺀다
        save(host, Sport.BADMINTON, null, 3, new PostConditions(Level.INTERMEDIATE, Level.ADVANCED, null, null, null, null));
        // 성별: 나는 여성
        save(host, Sport.BADMINTON, null, 4, new PostConditions(null, null, com.example.own.user.domain.Gender.MALE, null, null, null));
        // 나이: 나는 20대
        save(host, Sport.BADMINTON, null, 5, new PostConditions(null, null, null, 40, 50, null));
        // 그 종목 수준을 정하지 않았는데 수준 조건이 있는 글 (테니스 수준 없음)
        save(host, Sport.TENNIS, null, 6, new PostConditions(Level.ENTRY, Level.BEGINNER, null, null, null, null));
        long ok = save(host, Sport.BADMINTON, null, 7, new PostConditions(Level.ENTRY, Level.BEGINNER, null, 20, 39, null));
        claudePicks("답");

        ask("추천").andExpect(status().isOk());

        assertThat(sentCandidates()).extracting(AiRecommender.Candidate::postId).containsExactly(ok);
    }

    @Test
    void 후보가_없으면_AI를_부르지_않고_빈_배열과_안내를_준다() throws Exception {
        ask("추천").andExpect(status().isOk())
                .andExpect(jsonPath("$.reply").isNotEmpty())
                .andExpect(jsonPath("$.recommendations", hasSize(0)));

        verifyNoInteractions(recommender);
    }

    // --- AI의 답 ---

    @Test
    void AI가_후보에_없는_글을_고르면_버린다() throws Exception {
        long candidate = save(3);
        claudePicks("답", new AiRecommender.Pick(candidate + 9999, "없는 글"), new AiRecommender.Pick(candidate, "있는 글"));

        ask("추천").andExpect(status().isOk())
                .andExpect(jsonPath("$.recommendations", hasSize(1)))
                .andExpect(jsonPath("$.recommendations[0].post.postId").value(candidate))
                .andExpect(jsonPath("$.recommendations[0].reason").value("있는 글"));
    }

    @Test
    void 후보에_없는_다른_사람의_글_ID도_버린다() throws Exception {
        long candidate = save(3);
        long closed = save(4);
        jdbc.update("update posts set status = 'CLOSED', closed_reason = 'CAPACITY' where id = ?", closed);
        em.clear();
        claudePicks("답", new AiRecommender.Pick(closed, "마감된 글"));

        ask("추천").andExpect(status().isOk()).andExpect(jsonPath("$.recommendations", hasSize(0)));
        assertThat(candidate).isPositive();
    }

    @Test
    void 같은_글을_두_번_골라도_한_번만_나간다() throws Exception {
        long candidate = save(3);
        claudePicks("답", new AiRecommender.Pick(candidate, "처음"), new AiRecommender.Pick(candidate, "또"));

        ask("추천").andExpect(status().isOk())
                .andExpect(jsonPath("$.recommendations", hasSize(1)))
                .andExpect(jsonPath("$.recommendations[0].reason").value("처음"));
    }

    @Test
    void 모집글_정보는_AI가_쓴_것이_아니라_DB_값이다() throws Exception {
        long id = save(3);
        claudePicks("답", new AiRecommender.Pick(id, "이유"));

        ask("추천").andExpect(status().isOk())
                .andExpect(jsonPath("$.recommendations[0].post.title").value("글3"))
                .andExpect(jsonPath("$.recommendations[0].post.place").value("장소"))
                .andExpect(jsonPath("$.recommendations[0].post.capacity").value(6))
                .andExpect(jsonPath("$.recommendations[0].post.author.userId").value(host));
    }

    // --- 실패 처리 (FR-AI-02, FR-AI-03) ---

    @Test
    void AI가_시간_안에_답하지_못하면_504_AI_TIMEOUT() throws Exception {
        save(3);
        when(recommender.choose(any(), any())).thenThrow(new com.example.own.global.error.BusinessException(
                com.example.own.global.error.ErrorCode.AI_TIMEOUT));

        ask("추천").andExpect(status().isGatewayTimeout()).andExpect(jsonPath("$.code").value("AI_TIMEOUT"));
    }

    @Test
    void AI가_장애면_503_AI_UNAVAILABLE이고_조건_추천으로_대신하지_않는다() throws Exception {
        save(3);
        when(recommender.choose(any(), any())).thenThrow(new com.example.own.global.error.BusinessException(
                com.example.own.global.error.ErrorCode.AI_UNAVAILABLE));

        ask("추천").andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value("AI_UNAVAILABLE"))
                .andExpect(jsonPath("$.recommendations").doesNotExist());
    }

    @Test
    void 안내_문장이_비어_있으면_503_AI_UNAVAILABLE() throws Exception {
        save(3);
        claudePicks("   ");

        ask("추천").andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value("AI_UNAVAILABLE"));
    }

    @Test
    void 응답_형식이_깨져_안내_문장이나_추천_목록이_null이면_503_AI_UNAVAILABLE() throws Exception {
        save(3);
        when(recommender.choose(any(), any())).thenReturn(new AiRecommender.Selection(null, List.of()));
        ask("추천").andExpect(status().isServiceUnavailable());

        when(recommender.choose(any(), any())).thenReturn(new AiRecommender.Selection("답", null));
        ask("추천").andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value("AI_UNAVAILABLE"));
    }

    @Test
    void 고른_글이_모두_후보_밖이면_AI의_안내_대신_서버의_안내와_빈_추천을_준다() throws Exception {
        long candidate = save(3);
        claudePicks("99번 글을 추천해요", new AiRecommender.Pick(candidate + 9999, "없는 글"));

        ask("추천").andExpect(status().isOk())
                .andExpect(jsonPath("$.reply").value(org.hamcrest.Matchers.not("99번 글을 추천해요")))
                .andExpect(jsonPath("$.reply").isNotEmpty())
                .andExpect(jsonPath("$.recommendations", hasSize(0)));
    }

    @Test
    void AI가_일부만_후보_밖으로_골랐으면_맞는_글만_나가고_AI의_안내를_쓴다() throws Exception {
        long candidate = save(3);
        claudePicks("하나 골랐어요", new AiRecommender.Pick(candidate + 9999, "없는 글"), new AiRecommender.Pick(candidate, "좋아요"));

        ask("추천").andExpect(status().isOk()).andExpect(jsonPath("$.reply").value("하나 골랐어요"))
                .andExpect(jsonPath("$.recommendations", hasSize(1)));
    }

    @Test
    void 이유가_비어_있거나_null인_추천은_버린다() throws Exception {
        long a = save(3);
        long b = save(4);
        claudePicks("답", new AiRecommender.Pick(a, " "), new AiRecommender.Pick(b, null));

        ask("추천").andExpect(status().isOk()).andExpect(jsonPath("$.recommendations", hasSize(0)));
    }

    @Test
    void AI가_추천_없이_안내만_주면_그대로_빈_배열과_안내를_준다() throws Exception {
        save(3);
        claudePicks("지금 조건에 맞는 모임이 없어요. 다른 종목은 어때요?");

        ask("추천").andExpect(status().isOk())
                .andExpect(jsonPath("$.reply").value("지금 조건에 맞는 모임이 없어요. 다른 종목은 어때요?"))
                .andExpect(jsonPath("$.recommendations", hasSize(0)));
    }

    // --- 요청 검증·권한 ---

    @Test
    void 메시지가_500자면_받고_501자면_400_MESSAGE_TOO_LONG() throws Exception {
        save(3);
        claudePicks("답");

        ask("가".repeat(500)).andExpect(status().isOk());
        ask("가".repeat(501)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("MESSAGE_TOO_LONG"));
    }

    @Test
    void 글자_수는_이모지도_한_글자로_센다() throws Exception {
        save(3);
        claudePicks("답");

        ask("😀".repeat(500)).andExpect(status().isOk());
        ask("😀".repeat(501)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("MESSAGE_TOO_LONG"));
    }

    @Test
    void 너무_긴_메시지는_후보를_읽거나_AI를_부르기_전에_거절한다() throws Exception {
        save(3);

        ask("가".repeat(501)).andExpect(status().isBadRequest());

        verifyNoInteractions(recommender);
    }

    @Test
    void 메시지가_비었거나_없으면_400_INVALID_REQUEST() throws Exception {
        ask("{\"message\":\"\"}", me).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        ask("{\"message\":\"   \"}", me).andExpect(status().isBadRequest());
        ask("{}", me).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        ask("", me).andExpect(status().isBadRequest());

        verifyNoInteractions(recommender);
    }

    @Test
    void 토큰이_없으면_401_UNAUTHORIZED() throws Exception {
        mvc.perform(post("/v1/ai/recommendations").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"추천\"}"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        verifyNoInteractions(recommender);
    }

    @Test
    void 토큰의_회원이_DB에_없으면_404_USER_NOT_FOUND() throws Exception {
        ask("{\"message\":\"추천\"}", me + 1000).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));

        verifyNoInteractions(recommender);
    }

    @Test
    void 요청마다_따로_처리하고_대화_기록을_저장하지_않는다() throws Exception {
        long id = save(3);
        claudePicks("답", new AiRecommender.Pick(id, "이유"));

        ask("첫 질문").andExpect(status().isOk());
        ask("두 번째 질문").andExpect(status().isOk());

        // AI에는 매번 그 요청의 말만 간다 (이전 말을 붙이지 않는다)
        ArgumentCaptor<String> messages = ArgumentCaptor.forClass(String.class);
        verify(recommender, org.mockito.Mockito.times(2)).choose(messages.capture(), any());
        assertThat(messages.getAllValues()).containsExactly("첫 질문", "두 번째 질문");
    }
}
