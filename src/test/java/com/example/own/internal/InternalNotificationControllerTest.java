package com.example.own.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.internal.security.InternalTokenFilter;
import com.example.own.support.UserRows;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * POST /internal/v1/notifications (contracts/api/07-server-to-server.md, PRD BR-26).
 * 알림은 NotificationSender가 자기 트랜잭션으로 커밋하니, 이 클래스는 트랜잭션 없이 돌리고 만든 줄을 지운다.
 */
@SpringBootTest
class InternalNotificationControllerTest {

    static final String TOKEN = "test-internal-token";
    static final long MISSING_ID = Long.MAX_VALUE;
    static final String RECEIVER_NICK = "알림받는이35";
    static final String ACTOR_NICK = "요청한이35";

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcTemplate jdbc;

    MockMvc mvc;
    long receiverId;
    long actorId;
    long notificationBaseline;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        notificationBaseline = jdbc.queryForObject("select coalesce(max(id), 0) from notifications", Long.class);
        receiverId = UserRows.insert(jdbc, RECEIVER_NICK);
        actorId = UserRows.insert(jdbc, ACTOR_NICK);
    }

    @AfterEach
    void tearDown() {
        // setUp이 중간에 실패해도 남지 않게 닉네임으로 지운다
        jdbc.update("delete from notifications where id > ?", notificationBaseline);
        jdbc.update("delete from notification_settings where user_id in (select id from users where nickname in (?, ?))",
                RECEIVER_NICK, ACTOR_NICK);
        jdbc.update("delete from users where nickname in (?, ?)", RECEIVER_NICK, ACTOR_NICK);
    }

    @Test
    void 메시지_요청을_받으면_받는_사람에게_알림을_만들고_201로_번호를_준다() throws Exception {
        String body = create(receiverId, "MESSAGE_REQUEST_RECEIVED", 501, actorId)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(body, "$.notificationId")).longValue();

        Map<String, Object> row = jdbc.queryForMap("select * from notifications where id = ?", id);
        assertThat(row.get("user_id")).isEqualTo(receiverId);
        assertThat(row.get("type")).isEqualTo("MESSAGE_REQUEST_RECEIVED");
        assertThat(row.get("request_id")).isEqualTo(501L);
        assertThat(row.get("post_id")).isNull();
        assertThat((String) row.get("body")).contains("요청한이35");
    }

    @Test
    void 메시지_요청이_수락되면_보낸_사람에게_수락한_사람_이름으로_만든다() throws Exception {
        create(receiverId, "MESSAGE_REQUEST_ACCEPTED", 502, actorId).andExpect(status().isCreated());

        List<Map<String, Object>> rows = notifications();
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).get("user_id")).isEqualTo(receiverId);
        assertThat(rows.get(0).get("type")).isEqualTo("MESSAGE_REQUEST_ACCEPTED");
        assertThat((String) rows.get(0).get("body")).contains("요청한이35");
    }

    @Test
    void 받는_사람이_메시지_요청_알림을_껐으면_만들지_않고_notificationId는_null() throws Exception {
        jdbc.update("insert into notification_settings (user_id, post_cancelled, participation_cancelled, post_closed,"
                + " message_request, chat_banner, alliance) values (?, true, true, true, false, true, true)", receiverId);

        create(receiverId, "MESSAGE_REQUEST_RECEIVED", 501, actorId)
                .andExpect(status().isCreated())
                .andExpect(content().json("{\"notificationId\":null}", true));
        assertThat(notifications()).isEmpty();
    }

    @Test
    void 알림을_껐으면_수락됨도_만들지_않는다() throws Exception {
        jdbc.update("insert into notification_settings (user_id, post_cancelled, participation_cancelled, post_closed,"
                + " message_request, chat_banner, alliance) values (?, true, true, true, false, true, true)", receiverId);

        create(receiverId, "MESSAGE_REQUEST_ACCEPTED", 502, actorId)
                .andExpect(status().isCreated())
                .andExpect(content().json("{\"notificationId\":null}", true));
        assertThat(notifications()).isEmpty();
    }

    @Test
    void 종류가_틀리고_회원도_없으면_400이_먼저다() throws Exception {
        create(MISSING_ID, "POST_CLOSED", 501, actorId).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    void 메시지_요청_알림이_아닌_종류는_400_INVALID_REQUEST() throws Exception {
        for (String type : new String[] {"PARTICIPATION_CONFIRMED", "SCHEDULE_CHANGED", "POST_CANCELLED"}) {
            create(receiverId, type, 501, actorId).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        }
        assertThat(notifications()).isEmpty();
    }

    @Test
    void 칸이_빠지거나_형식이_틀리면_400_INVALID_REQUEST() throws Exception {
        for (String body : new String[] {
                "{\"type\":\"MESSAGE_REQUEST_RECEIVED\",\"requestId\":1,\"actorUserId\":" + actorId + "}",
                "{\"userId\":" + receiverId + ",\"requestId\":1,\"actorUserId\":" + actorId + "}",
                "{\"userId\":" + receiverId + ",\"type\":\"MESSAGE_REQUEST_RECEIVED\",\"actorUserId\":" + actorId + "}",
                "{\"userId\":" + receiverId + ",\"type\":\"MESSAGE_REQUEST_RECEIVED\",\"requestId\":1}",
                "{\"userId\":" + receiverId + ",\"type\":\"CHAT_MESSAGE\",\"requestId\":1,\"actorUserId\":" + actorId
                        + "}",
                "not json"}) {
            send(body).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        }
        assertThat(notifications()).isEmpty();
    }

    @Test
    void 받는_사람이나_actor가_없으면_404_USER_NOT_FOUND() throws Exception {
        create(MISSING_ID, "MESSAGE_REQUEST_RECEIVED", 501, actorId).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
        create(receiverId, "MESSAGE_REQUEST_RECEIVED", 501, MISSING_ID).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
        assertThat(notifications()).isEmpty();
    }

    @Test
    void 내부_토큰이_없거나_틀리면_401이고_만들지_않는다() throws Exception {
        String body = body(receiverId, "MESSAGE_REQUEST_RECEIVED", 501, actorId);
        mvc.perform(post("/internal/v1/notifications").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        mvc.perform(post("/internal/v1/notifications").header(InternalTokenFilter.HEADER, "wrong")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        assertThat(notifications()).isEmpty();
    }

    private List<Map<String, Object>> notifications() {
        // 다른 테스트의 알림 스레드가 늦게 넣은 줄에 흔들리지 않게 이 테스트의 회원만 본다
        return jdbc.queryForList("select * from notifications where id > ? and user_id in (?, ?, ?) order by id",
                notificationBaseline, receiverId, actorId, MISSING_ID);
    }

    private ResultActions create(long userId, String type, long requestId, long actorUserId) throws Exception {
        return send(body(userId, type, requestId, actorUserId));
    }

    private static String body(long userId, String type, long requestId, long actorUserId) {
        return "{\"userId\":" + userId + ",\"type\":\"" + type + "\",\"requestId\":" + requestId
                + ",\"actorUserId\":" + actorUserId + "}";
    }

    private ResultActions send(String body) throws Exception {
        return mvc.perform(post("/internal/v1/notifications").header(InternalTokenFilter.HEADER, TOKEN)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }
}
