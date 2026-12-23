package com.example.own.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.event.EventPayload;
import com.example.own.event.EventPublisher;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.internal.security.InternalTokenFilter;
import com.example.own.moderation.domain.ModerationCategory;
import com.example.own.moderation.repository.FlaggedContentRepository;
import com.example.own.moderation.repository.ModeratedMessageRepository;
import com.example.own.moderation.service.ContentModerator;
import com.example.own.moderation.service.StrikeRecorder;
import com.example.own.notification.domain.NotificationType;
import com.example.own.notification.service.NotificationMessage;
import com.example.own.notification.service.NotificationSender;
import com.example.own.support.UserRows;
import jakarta.persistence.EntityManager;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** POST /internal/v1/moderation/chat-messages (contracts/api/07-server-to-server.md, PRD v2 BR-77, BR-79, BR-85). */
@SpringBootTest
@Transactional
@ExtendWith(OutputCaptureExtension.class)
class InternalModerationControllerTest {

    static final String BAD = "나쁜말";

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    EntityManager em;

    @Autowired
    StrikeRecorder recorder;

    @Autowired
    FlaggedContentRepository contents;

    @Autowired
    ModeratedMessageRepository messages;

    @MockitoBean
    ContentModerator moderator;

    @MockitoBean
    EventPublisher events;

    @MockitoBean
    NotificationSender notifications;

    MockMvc mvc;
    long user;
    long other;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        user = UserRows.insert(jdbc, "스매시");
        other = UserRows.insert(jdbc, "셔틀콕");
        when(moderator.inspect(anyList())).thenAnswer(call -> call.<List<String>>getArgument(0).stream()
                .map(text -> text.contains(BAD) ? List.of(ModerationCategory.INSULT) : List.<ModerationCategory>of())
                .toList());
    }

    @Test
    void 메시지마다_결과를_주고_걸린_원문만_보관한다() throws Exception {
        moderate(message(1, user, "내일 봬요"), message(2, other, BAD)).andExpect(status().isOk())
                .andExpect(jsonPath("$.results[*].messageId").value(contains(1, 2)))
                .andExpect(jsonPath("$.results[*].flagged").value(contains(false, true)))
                .andExpect(jsonPath("$.results[0].categories").value(hasSize(0)))
                .andExpect(jsonPath("$.results[1].categories").value(contains("INSULT")));

        assertThat(strikes(user)).isZero();
        assertThat(strikes(other)).isEqualTo(1);
        assertThat(jdbc.queryForList("select content from flagged_contents", String.class)).containsExactly(BAD);
        assertThat(jdbc.queryForList("select source from flagged_contents", String.class))
                .containsExactly("GROUP_CHAT");
    }

    @Test
    void 한_번의_검사에서_여러_개가_걸려도_한_번으로_센다() throws Exception {
        moderate(message(1, user, BAD + 1), message(2, user, BAD + 2), message(3, user, BAD + 3))
                .andExpect(jsonPath("$.results[*].flagged").value(contains(true, true, true)));

        assertThat(strikes(user)).isEqualTo(1);
        assertThat(contents()).isEqualTo(3);
    }

    /** PRD v2 BR-85, BR-108. 원문은 알림에 넣지 않는다 */
    @Test
    void 한_번의_검사에서_여러_개가_걸리면_알림은_하나이고_항목을_합친다() throws Exception {
        when(moderator.inspect(anyList())).thenReturn(List.of(List.of(ModerationCategory.PERSONAL_INFO),
                List.of(ModerationCategory.INSULT), List.of()));

        moderate(message(1, user, BAD), message(2, user, BAD), message(3, other, "안녕")).andExpect(status().isOk());

        assertThat(Mockito.mockingDetails(notifications).getInvocations()).singleElement().satisfies(call -> {
            NotificationMessage message = call.getArgument(0);
            assertThat(message.userId()).isEqualTo(user);
            assertThat(message.type()).isEqualTo(NotificationType.MODERATION_WARNED);
            assertThat(message.body()).startsWith("단체 채팅이").contains("항목: 욕설·모욕, 개인정보·사적 접근.")
                    .doesNotContain(BAD);
        });
    }

    @Test
    void 댓글과_채팅을_합쳐서_세고_타임아웃이면_Nest에_알린다() throws Exception {
        recorder.recordComment(user, BAD, Instant.now(), List.of(ModerationCategory.INSULT));
        verify(events, never()).publish(new EventPayload.UserTimeoutChanged(user));

        moderate(message(1, user, BAD));

        assertThat(strikes(user)).isEqualTo(2);
        verify(events, times(1)).publish(new EventPayload.UserTimeoutChanged(user));
    }

    @Test
    void 마지막으로_횟수가_오르기_전에_보낸_메시지는_가리기만_한다() throws Exception {
        Instant before = Instant.now().minus(Duration.ofMinutes(5));
        moderate(message(1, user, BAD));

        moderate(message(2, user, BAD, before)).andExpect(jsonPath("$.results[0].flagged").value(true));

        assertThat(strikes(user)).isEqualTo(1);
        assertThat(contents()).isEqualTo(1);
    }

    @Test
    void 이미_검사한_메시지는_AI를_부르지_않고_처음_결과를_준다() throws Exception {
        moderate(message(1, user, BAD), message(2, user, "안녕"));

        moderate(message(1, user, BAD), message(2, user, "안녕"), message(3, user, "새 메시지"))
                .andExpect(jsonPath("$.results[*].flagged").value(contains(true, false, false)))
                .andExpect(jsonPath("$.results[0].categories").value(contains("INSULT")));
        moderate(message(1, user, BAD)).andExpect(jsonPath("$.results[0].flagged").value(true));

        assertThat(strikes(user)).isEqualTo(1);
        verify(moderator).inspect(List.of("새 메시지"));
        verify(moderator, times(2)).inspect(anyList());
    }

    @Test
    void AI가_답하지_않으면_하나도_처리하지_않고_나중에_다시_할_수_있다() throws Exception {
        when(moderator.inspect(List.of(BAD))).thenThrow(new BusinessException(ErrorCode.MODERATION_UNAVAILABLE))
                .thenReturn(List.of())
                .thenReturn(List.of(List.of(ModerationCategory.HATE)));

        for (int i = 0; i < 2; i++) { // 장애, 결과 개수가 틀림
            moderate(message(1, user, BAD)).andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.code").value("MODERATION_UNAVAILABLE"));
            assertThat(strikes(user)).isZero();
        }
        moderate(message(1, user, BAD)).andExpect(jsonPath("$.results[0].categories").value(contains("HATE")));
        assertThat(strikes(user)).isEqualTo(1);
    }

    @Test
    void 없는_회원의_메시지는_가리기만_한다() throws Exception {
        moderate(message(1, Long.MAX_VALUE, BAD)).andExpect(jsonPath("$.results[0].flagged").value(true));

        assertThat(strikes(Long.MAX_VALUE)).isZero();
    }

    @Test
    void DIRECT가_있으면_하나도_검사하지_않는다() throws Exception {
        moderate(message(1, user, BAD), message(2, user, BAD).replace("GROUP", "DIRECT"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

        verify(moderator, never()).inspect(anyList());
        assertThat(strikes(user)).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"messages\": []}", "{\"messages\": [null]}",
            "{\"messages\": [{\"messageId\": 1, \"roomType\": \"GROUP\", \"userId\": 1}]}"})
    void 형식이_틀리면_INVALID_REQUEST다(String body) throws Exception {
        send(body).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    void 스무_개까지만_받고_토큰이_없으면_401이다() throws Exception {
        String[] many = new String[21];
        for (int i = 0; i < many.length; i++) {
            many[i] = message(i + 1, user, "안녕");
        }
        moderate(many).andExpect(status().isBadRequest());
        mvc.perform(post("/internal/v1/moderation/chat-messages").contentType(MediaType.APPLICATION_JSON)
                .content("{\"messages\": []}")).andExpect(status().isUnauthorized());
    }

    @Test
    void 원문이_로그에_남지_않는다(CapturedOutput output) throws Exception {
        moderate(message(1, user, BAD));
        moderate(message(2, user, BAD).replace("GROUP", "DIRECT"));
        moderate(message(3, user, BAD).replace("" + user, "null"));
        when(moderator.inspect(anyList())).thenReturn(List.of());
        moderate(message(4, user, BAD));

        assertThat(output).contains("AI 검사 결과의 개수가 다르다").doesNotContain(BAD);
    }

    @Test
    void 보관_기간이_지난_원문과_결과만_지운다() throws Exception {
        moderate(message(1, user, BAD));
        em.flush();
        Instant now = Instant.now();

        assertThat(contents.purge(now.minus(Duration.ofDays(30)))).isZero();
        assertThat(messages.purge(now.minus(Duration.ofDays(30)))).isZero();
        assertThat(contents.purge(now.plusSeconds(1))).isEqualTo(1);
        assertThat(messages.purge(now.plusSeconds(1))).isEqualTo(1);
        // 원문을 지워도 횟수는 남는다
        assertThat(strikes(user)).isEqualTo(1);
    }

    private static String message(long id, long userId, String content) {
        return message(id, userId, content, Instant.now().plusSeconds(1));
    }

    private static String message(long id, long userId, String content, Instant createdAt) {
        return """
                {"messageId": %d, "roomType": "GROUP", "userId": %d, "content": "%s", "createdAt": "%s"}
                """.formatted(id, userId, content, createdAt);
    }

    private ResultActions moderate(String... items) throws Exception {
        return send("{\"messages\": [" + String.join(",", items) + "]}");
    }

    private ResultActions send(String body) throws Exception {
        return mvc.perform(post("/internal/v1/moderation/chat-messages")
                .header(InternalTokenFilter.HEADER, "test-internal-token")
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private int strikes(long userId) {
        em.flush();
        return jdbc.queryForObject("select count(*) from moderation_strikes where user_id = ?", Integer.class, userId);
    }

    private int contents() {
        em.flush();
        return jdbc.queryForObject("select count(*) from flagged_contents", Integer.class);
    }
}
