package com.example.own.video.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.grade.service.OwnLevels;
import com.example.own.notification.domain.NotificationType;
import com.example.own.notification.service.NotificationMessage;
import com.example.own.notification.service.NotificationSender;
import com.example.own.support.UserRows;
import com.example.own.user.domain.Level;
import com.example.own.user.domain.Sport;
import com.example.own.user.domain.SportPreference;
import com.example.own.video.domain.VideoConfidence;
import com.example.own.video.domain.VideoFailureReason;
import com.example.own.video.domain.VideoJudgement;
import com.example.own.video.domain.VideoMotion;
import com.example.own.video.domain.VideoScores;
import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.task.TaskExecutor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** AI 영상 등급 API (contracts/api/13-video-grade.md, PRD v2 BR-95~111). 분석은 요청 안에서 바로 돌게 바꾼다. */
@SpringBootTest
@Transactional
class VideoGradeApiTest {

    @Autowired
    WebApplicationContext context;

    @Autowired
    JwtTokenProvider tokenProvider;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    EntityManager em;

    @Autowired
    OwnLevels ownLevels;

    @Autowired
    VideoAnalysisCleaner cleaner;

    @Autowired
    VideoAnalysisRecords records;

    @MockitoBean
    VideoJudge judge;

    @MockitoBean
    NotificationSender notifications;

    @MockitoBean(name = VideoExecutorConfig.NAME)
    TaskExecutor executor;

    MockMvc mvc;
    long me;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        doAnswer(call -> {
            call.<Runnable>getArgument(0).run();
            return null;
        }).when(executor).execute(any());
        me = UserRows.insert(jdbc, "영상회원");
        judged(3, 3, 2, 3);
    }

    @Test
    void 동작_목록은_로그인_없이_보고_열다섯_종목의_쉰다섯_동작이다() throws Exception {
        String body = mvc.perform(get("/v1/ai/video-motions")).andExpect(status().isOk())
                .andExpect(jsonPath("$.maxDurationSeconds").value(15))
                .andExpect(content().json("""
                        {"frame": {"minCount": 4, "maxCount": 12, "maxLongSide": 1024, "maxBytes": 1048576}}"""))
                .andExpect(jsonPath("$.sports.length()").value(15))
                .andExpect(jsonPath("$.sports[0].sport").value("BADMINTON"))
                .andExpect(jsonPath("$.sports[0].motions[0].code").value("BADMINTON_HIGH_CLEAR"))
                .andExpect(jsonPath("$.sports[0].motions[0].name").value("하이클리어"))
                .andExpect(jsonPath("$.sports[0].motions[0].angle").value("옆"))
                .andExpect(jsonPath("$.sports[14].motions[2].code").value("CLIMBING_OVERHANG"))
                .andReturn().getResponse().getContentAsString();

        assertThat(JsonPath.<List<String>>read(body, "$.sports[*].motions[*].code")).hasSize(55);
        assertThat(JsonPath.<List<String>>read(body, "$.sports[*].sport")).doesNotContain("OTHER");
    }

    // --- 분석 시작 ---

    @Test
    void 사진을_보내면_202로_시작하고_끝나면_결과와_알림을_준다() throws Exception {
        String body = analyze("BADMINTON", "BADMINTON_SMASH", "true", 4).andExpect(status().isAccepted())
                .andExpect(jsonPath("$.length()").value(5))
                .andExpect(jsonPath("$.sport").value("BADMINTON"))
                .andExpect(jsonPath("$.motion").value("BADMINTON_SMASH"))
                .andExpect(jsonPath("$.status").value("ANALYZING"))
                .andExpect(jsonPath("$.createdAt").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        long id = JsonPath.<Integer>read(body, "$.analysisId");

        analysis(me, id).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(9))
                .andExpect(jsonPath("$.motionName").value("스매시"))
                .andExpect(jsonPath("$.status").value("DONE"))
                .andExpect(jsonPath("$.failureReason").isEmpty())
                .andExpect(jsonPath("$.finishedAt").isNotEmpty())
                .andExpect(content().json("""
                        {"result": {"scores": {"ready": 3, "motion": 3, "balance": 2, "finish": 3}, "average": 2.75,
                          "level": "INTERMEDIATE", "confidence": "MEDIUM", "strengths": ["앞에서 쳐요."],
                          "improvements": ["두 발로 디뎌요.", "무릎을 굽혀요."]}}"""));
        NotificationMessage sent = notified();
        assertThat(sent.type()).isEqualTo(NotificationType.VIDEO_ANALYSIS_FINISHED);
        assertThat(sent.userId()).isEqualTo(me);
        assertThat(sent.analysisId()).isEqualTo(id);
        assertThat(sent.aiGenerated()).isFalse();
    }

    @Test
    void 처음에_동의하지_않으면_사진을_AI에_보내지_않고_동의는_한_번만_받는다() throws Exception {
        rejected(analyze("BADMINTON", "BADMINTON_SMASH", null, 4), 409, "VIDEO_CONSENT_REQUIRED");
        rejected(analyze("BADMINTON", "BADMINTON_SMASH", "false", 4), 409, "VIDEO_CONSENT_REQUIRED");
        verify(judge, never()).judge(any(), any());
        assertThat(count("video_analyses")).isZero();
        grades().andExpect(jsonPath("$.consented").value(false)).andExpect(jsonPath("$.sports").isEmpty());

        analyze("BADMINTON", "BADMINTON_SMASH", "true", 4).andExpect(status().isAccepted());
        analyze("BADMINTON", "BADMINTON_SMASH", null, 4).andExpect(status().isAccepted());

        assertThat(count("video_consents")).isEqualTo(1);
        grades().andExpect(jsonPath("$.consented").value(true));
    }

    @ParameterizedTest
    @CsvSource({"BADMINTON, TENNIS_SERVE", "OTHER, BADMINTON_SMASH", "BADMINTON, NOTHING", "NOTHING, BADMINTON_SMASH",
            "BADMINTON,"})
    void 그_종목의_동작이_아니면_INVALID_REQUEST다(String sport, String motion) throws Exception {
        rejected(analyze(sport, motion, "true", 4), 400, "INVALID_REQUEST");
    }

    @Test
    void 사진_수와_형식이_틀리면_저장하지_않는다() throws Exception {
        rejected(analyze("BADMINTON", "BADMINTON_SMASH", "true", 3), 400, "INVALID_FRAME_COUNT");
        rejected(analyze("BADMINTON", "BADMINTON_SMASH", "true", 13), 400, "INVALID_FRAME_COUNT");
        rejected(analyze("BADMINTON", "BADMINTON_SMASH", "true", 0), 400, "INVALID_FRAME_COUNT");

        assertThat(count("video_analyses")).isZero();
        assertThat(count("video_consents")).isZero();
    }

    @Test
    void 분석하지_못하면_이유를_주고_예전_결과는_그대로_둔다() throws Exception {
        long done = analyzed(VideoMotion.BADMINTON_SMASH);
        when(judge.judge(any(), any())).thenThrow(new VideoJudge.CannotJudgeException(VideoFailureReason.NO_PERSON));

        long failed = analyzed(VideoMotion.BADMINTON_SMASH);

        analysis(me, failed).andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.failureReason").value("NO_PERSON"))
                .andExpect(jsonPath("$.result").isEmpty()).andExpect(jsonPath("$.finishedAt").isNotEmpty());
        grades().andExpect(jsonPath("$.sports[0].motions[0].analysisId").value(done));
        assertThat(notified().body()).contains("사람이 잘 보이지 않아요");
    }

    @Test
    void 남의_분석은_보이지_않고_로그인해야_쓴다() throws Exception {
        long id = analyzed(VideoMotion.BADMINTON_SMASH);
        long other = UserRows.insert(jdbc, "다른회원");

        rejected(analysis(other, id), 404, "VIDEO_ANALYSIS_NOT_FOUND");
        rejected(analysis(me, 999_999), 404, "VIDEO_ANALYSIS_NOT_FOUND");
        for (String path : new String[] {"/v1/ai/video-analyses/" + id, "/v1/me/video-grades"}) {
            mvc.perform(get(path)).andExpect(status().isUnauthorized());
        }
        mvc.perform(multipart("/v1/ai/video-analyses")).andExpect(status().isUnauthorized());
        mvc.perform(delete("/v1/me/video-grades/BADMINTON_SMASH")).andExpect(status().isUnauthorized());
    }

    // --- 등급 ---

    @Test
    void 종목_등급은_동작별_최신_결과만으로_정하고_최근에_분석한_순으로_준다() throws Exception {
        judged(4, 4, 4, 4);
        analyzed(VideoMotion.BADMINTON_SMASH);
        analyzed(VideoMotion.TENNIS_SERVE);
        judged(3, 3, 2, 3);
        analyzed(VideoMotion.BADMINTON_SMASH);
        judged(2, 2, 2, 2);
        analyzed(VideoMotion.BADMINTON_HAIRPIN);

        grades().andExpect(jsonPath("$.sports[*].sport").value(contains("BADMINTON", "TENNIS")))
                .andExpect(jsonPath("$.sports[0].average").value(2.38))
                .andExpect(jsonPath("$.sports[0].level").value("BEGINNER"))
                .andExpect(jsonPath("$.sports[0].motions[*].motion").value(
                        contains("BADMINTON_HAIRPIN", "BADMINTON_SMASH")))
                .andExpect(jsonPath("$.sports[0].motions[1].result.average").value(2.75))
                .andExpect(jsonPath("$.sports[0].motions[1].motionName").value("스매시"))
                .andExpect(jsonPath("$.sports[1].level").value("ADVANCED"));
    }

    @Test
    void 프로필에는_등급만_보이고_관심_종목이_아니어도_나온다() throws Exception {
        analyzed(VideoMotion.BADMINTON_SMASH);

        String body = mvc.perform(get("/v1/users/{id}", me)).andExpect(status().isOk())
                .andExpect(jsonPath("$.sportRecords.length()").value(1))
                .andExpect(jsonPath("$.sportRecords[0].sport").value("BADMINTON"))
                .andExpect(jsonPath("$.sportRecords[0].ownLevel").value("INTERMEDIATE"))
                .andExpect(content().json("""
                        {"sportRecords": [{"videoGrade": {"level": "INTERMEDIATE", "motions": [
                          {"motion": "BADMINTON_SMASH", "name": "스매시", "level": "INTERMEDIATE"}]}}]}"""))
                .andReturn().getResponse().getContentAsString();

        assertThat(body).doesNotContain("scores", "confidence", "strengths", "improvements", "analysisId");
        mvc.perform(get("/v1/me").header("Authorization", bearer(me)))
                .andExpect(jsonPath("$.sportRecords[0].videoGrade.level").value("INTERMEDIATE"));
    }

    @Test
    void 결과를_지우면_예전_것까지_없어지고_분석_중인_것은_남는다() throws Exception {
        long first = analyzed(VideoMotion.BADMINTON_SMASH);
        analyzed(VideoMotion.BADMINTON_SMASH);
        long kept = analyzed(VideoMotion.BADMINTON_HAIRPIN);
        long analyzing = analyzing(Instant.now());

        remove("BADMINTON_SMASH").andExpect(status().isNoContent());

        rejected(analysis(me, first), 404, "VIDEO_ANALYSIS_NOT_FOUND");
        analysis(me, analyzing).andExpect(jsonPath("$.status").value("ANALYZING"))
                .andExpect(jsonPath("$.result").isEmpty()).andExpect(jsonPath("$.finishedAt").isEmpty());
        grades().andExpect(jsonPath("$.sports[0].motions[*].analysisId").value(contains((int) kept)));
        remove("BADMINTON_HAIRPIN");
        grades().andExpect(jsonPath("$.sports").isEmpty());
        remove("BADMINTON_HAIRPIN").andExpect(status().isNoContent());
        rejected(remove("NOTHING"), 400, "INVALID_REQUEST");
    }

    @Test
    void OWN_등급은_경기_결과가_없을_때만_영상_등급에서_시작한다() throws Exception {
        UserRows.insertSports(jdbc, me, new SportPreference(Sport.BADMINTON, null, Level.ENTRY));
        assertThat(ownLevel()).isEqualTo(Level.ENTRY);

        analyzed(VideoMotion.BADMINTON_SMASH);
        assertThat(ownLevel()).isEqualTo(Level.INTERMEDIATE);
        assertThat(ownLevels.gradedOf(List.of(me), Sport.BADMINTON)).containsEntry(me, Level.INTERMEDIATE);
        assertThat(ownLevels.gradedOf(me)).containsEntry(Sport.BADMINTON, Level.INTERMEDIATE);

        remove("BADMINTON_SMASH");
        assertThat(ownLevel()).as("남은 결과가 없으면 본인 수준").isEqualTo(Level.ENTRY);

        jdbc.update("insert into own_levels (user_id, sport, level, recent) values (?, 'BADMINTON', 'BEGINNER', 'S')",
                me);
        judged(4, 4, 4, 4);
        analyzed(VideoMotion.BADMINTON_SMASH);
        assertThat(ownLevel()).as("경기 결과가 반영된 뒤에는 바뀌지 않는다").isEqualTo(Level.BEGINNER);
        assertThat(ownLevels.gradedOf(List.of(me), Sport.BADMINTON)).containsEntry(me, Level.BEGINNER);
        assertThat(ownLevels.gradedOf(me)).containsEntry(Sport.BADMINTON, Level.BEGINNER);
    }

    // --- 끝내지 못한 분석 ---

    @Test
    void 서버가_다시_켜지면_남은_분석을_AI_ERROR로_끝내고_알린다() throws Exception {
        long old = analyzing(Instant.now().minusSeconds(60));
        long fresh = analyzing(Instant.now().plusSeconds(60));

        assertThat(cleaner.failUnfinished(Instant.now())).isEqualTo(1);

        analysis(me, old).andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.failureReason").value("AI_ERROR"));
        analysis(me, fresh).andExpect(jsonPath("$.status").value("ANALYZING"));
        assertThat(notified().analysisId()).isEqualTo(old);
    }

    @Test
    void 이미_끝난_분석은_늦은_결과로_바뀌지_않고_알림도_한_번이다() throws Exception {
        long id = analyzed(VideoMotion.BADMINTON_SMASH);

        records.fail(id, VideoFailureReason.AI_ERROR);

        analysis(me, id).andExpect(jsonPath("$.status").value("DONE"));
        verify(notifications, org.mockito.Mockito.times(1)).send(any());
    }

    // --- 준비 ---

    private void judged(int ready, int motion, int balance, int finish) {
        doAnswer(call -> new VideoJudgement(new VideoScores(ready, motion, balance, finish), VideoConfidence.MEDIUM,
                List.of("앞에서 쳐요."), List.of("두 발로 디뎌요.", "무릎을 굽혀요."))).when(judge).judge(any(), any());
    }

    private long analyzed(VideoMotion motion) throws Exception {
        String body = analyze(motion.sport().name(), motion.name(), "true", 4).andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.<Integer>read(body, "$.analysisId");
    }

    private long analyzing(Instant createdAt) {
        jdbc.update("insert into video_analyses (user_id, motion, status, created_at) "
                + "values (?, 'BADMINTON_SMASH', 'ANALYZING', ?)", me, java.sql.Timestamp.from(createdAt));
        return jdbc.queryForObject("select max(id) from video_analyses", Long.class);
    }

    private ResultActions analyze(String sport, String motion, String consent, int frames) throws Exception {
        var request = multipart("/v1/ai/video-analyses");
        for (var file : FrameFiles.files(frames)) {
            request.file((MockMultipartFile) file);
        }
        request.header("Authorization", bearer(me)).param("sport", sport);
        if (motion != null) {
            request.param("motion", motion);
        }
        if (consent != null) {
            request.param("consent", consent);
        }
        ResultActions result = mvc.perform(request);
        flush();
        return result;
    }

    private ResultActions analysis(long userId, long id) throws Exception {
        flush();
        return mvc.perform(get("/v1/ai/video-analyses/{id}", id).header("Authorization", bearer(userId)));
    }

    private ResultActions grades() throws Exception {
        flush();
        return mvc.perform(get("/v1/me/video-grades").header("Authorization", bearer(me)))
                .andExpect(status().isOk());
    }

    private ResultActions remove(String motion) throws Exception {
        ResultActions result = mvc.perform(delete("/v1/me/video-grades/{motion}", motion)
                .header("Authorization", bearer(me)));
        flush();
        return result;
    }

    private Level ownLevel() {
        flush();
        return ownLevels.of(me, Sport.BADMINTON, Level.ENTRY);
    }

    private NotificationMessage notified() {
        ArgumentCaptor<NotificationMessage> message = ArgumentCaptor.forClass(NotificationMessage.class);
        verify(notifications, org.mockito.Mockito.atLeastOnce()).send(message.capture());
        return message.getValue();
    }

    private int count(String table) {
        flush();
        return jdbc.queryForObject("select count(*) from " + table, Integer.class);
    }

    private void flush() {
        em.flush();
        em.clear();
    }

    private String bearer(long userId) {
        return "Bearer " + tokenProvider.issueAccess(userId).value();
    }

    private static void rejected(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }
}
