package com.example.own.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.global.paging.IdCursor;
import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.notification.service.NotificationMessage;
import com.example.own.notification.service.NotificationSender;
import com.example.own.post.domain.ClosedReason;
import com.example.own.support.UserRows;
import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;

/** 알림 목록·안 읽은 수·읽음 처리 (contracts/api/05-mypage-notification.md, FR-NOTI-04, FR-NOTI-05). */
@SpringBootTest
@Transactional
class NotificationControllerTest {

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    JwtTokenProvider tokenProvider;

    @PersistenceContext
    EntityManager entityManager;

    @Autowired
    NotificationSender sender;

    @Autowired
    PlatformTransactionManager txManager;

    MockMvc mvc;
    long meId;
    long otherId;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        meId = UserRows.insert(jdbc, "셔틀콕");
        otherId = UserRows.insert(jdbc, "스매시");
    }

    // ---------- GET /v1/notifications ----------

    @Test
    void 내_알림을_최신순으로_계약_형식대로_준다() throws Exception {
        long older = insertPostNotification(meId, "SCHEDULE_CHANGED", 42L, false, "2026-12-02 13:30:00+00:00");
        long newer = insertRequestNotification(meId, "MESSAGE_REQUEST_RECEIVED", 501L, true);

        list(meId, "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.content[0].notificationId").value(newer))
                .andExpect(jsonPath("$.content[0].type").value("MESSAGE_REQUEST_RECEIVED"))
                .andExpect(jsonPath("$.content[0].postId").value((Object) null))
                .andExpect(jsonPath("$.content[0].requestId").value(501))
                .andExpect(jsonPath("$.content[0].read").value(true))
                .andExpect(jsonPath("$.content[1].notificationId").value(older))
                .andExpect(jsonPath("$.content[1].type").value("SCHEDULE_CHANGED"))
                .andExpect(jsonPath("$.content[1].title").value("일정이 바뀌었어요"))
                .andExpect(jsonPath("$.content[1].body").value("본문"))
                .andExpect(jsonPath("$.content[1].postId").value(42))
                .andExpect(jsonPath("$.content[1].requestId").value((Object) null))
                .andExpect(jsonPath("$.content[1].read").value(false))
                .andExpect(jsonPath("$.content[1].createdAt").value("2026-12-02T22:30:00+09:00"))
                .andExpect(jsonPath("$.content[1].aiGenerated").value(false))
                .andExpect(jsonPath("$.content[1].length()").value(11))
                .andExpect(jsonPath("$.nextCursor").value((Object) null))
                .andExpect(jsonPath("$.hasNext").value(false));
    }

    @Test
    void 남의_알림은_보이지_않는다() throws Exception {
        insertPostNotification(otherId, "POST_CLOSED", 42L, false, null);

        list(meId, "").andExpect(jsonPath("$.content", hasSize(0)))
                .andExpect(jsonPath("$.hasNext").value(false));
    }

    @Test
    void 커서로_다음_페이지를_읽는다() throws Exception {
        long a = insertPostNotification(meId, "POST_CLOSED", 1L, false, null);
        long b = insertPostNotification(meId, "POST_CLOSED", 2L, false, null);
        long c = insertPostNotification(meId, "POST_CLOSED", 3L, false, null);

        String first = body(list(meId, "?size=2")
                .andExpect(jsonPath("$.hasNext").value(true))
                .andExpect(jsonPath("$.nextCursor").value(IdCursor.encode(b))));
        assertThat(ids(first)).containsExactly(c, b);

        String cursor = JsonPath.read(first, "$.nextCursor");
        String second = body(list(meId, "?size=2&cursor=" + cursor)
                .andExpect(jsonPath("$.hasNext").value(false))
                .andExpect(jsonPath("$.nextCursor").value((Object) null)));
        assertThat(ids(second)).containsExactly(a);
    }

    @Test
    void 알림_만들기로_만든_알림이_목록에_초_단위_서울_시간으로_나온다() throws Exception {
        // create는 새 트랜잭션으로 커밋하니, 테스트가 끝나면 따로 지운다.
        // notifications에 users FK가 없고 테스트 DB가 H2(READ COMMITTED)라서 커밋 안 된 회원 행과 섞여도 동작한다
        long id = sender.create(NotificationMessage.postClosed(meId, 42, "배드민턴", ClosedReason.CAPACITY));
        try {
            list(meId, "")
                    .andExpect(jsonPath("$.content[0].notificationId").value(id))
                    .andExpect(jsonPath("$.content[0].type").value("POST_CLOSED"))
                    .andExpect(jsonPath("$.content[0].body").value("배드민턴 정원이 다 차서 모집이 끝났어요."))
                    .andExpect(jsonPath("$.content[0].read").value(false))
                    .andExpect(jsonPath("$.content[0].createdAt")
                            .value(matchesPattern("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\+09:00")));
        } finally {
            TransactionTemplate cleanup = new TransactionTemplate(txManager);
            cleanup.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            cleanup.executeWithoutResult(status -> jdbc.update("delete from notifications where id = ?", id));
        }
    }

    @Test
    void size는_1부터_50까지_받는다() throws Exception {
        insertPostNotification(meId, "POST_CLOSED", 1L, false, null);
        insertPostNotification(meId, "POST_CLOSED", 2L, false, null);

        list(meId, "?size=1").andExpect(status().isOk()).andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.hasNext").value(true));
        list(meId, "?size=50").andExpect(status().isOk()).andExpect(jsonPath("$.content", hasSize(2)));
    }

    @Test
    void 남의_알림_번호로_만든_커서를_써도_내_알림만_나온다() throws Exception {
        long mine = insertPostNotification(meId, "POST_CLOSED", 1L, false, null);
        long others = insertPostNotification(otherId, "POST_CLOSED", 2L, false, null);

        String page = body(list(meId, "?cursor=" + IdCursor.encode(others + 1)));
        assertThat(ids(page)).containsExactly(mine);
    }

    @Test
    void 기본_크기는_20개다() throws Exception {
        for (int i = 0; i < 21; i++) {
            insertPostNotification(meId, "POST_CLOSED", (long) i + 1, false, null);
        }

        list(meId, "").andExpect(jsonPath("$.content", hasSize(20)))
                .andExpect(jsonPath("$.hasNext").value(true));
    }

    @Test
    void size나_커서가_틀리면_400() throws Exception {
        for (String query : List.of("?size=0", "?size=51", "?size=abc", "?cursor=nope")) {
            list(meId, query).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        }
    }

    // ---------- GET /v1/notifications/unread-count ----------

    @Test
    void 안_읽은_내_알림_수를_준다() throws Exception {
        insertPostNotification(meId, "POST_CLOSED", 1L, false, null);
        insertPostNotification(meId, "POST_CLOSED", 2L, false, null);
        insertPostNotification(meId, "POST_CLOSED", 3L, true, null);
        insertPostNotification(otherId, "POST_CLOSED", 4L, false, null);

        unreadCount(meId).andExpect(status().isOk())
                .andExpect(content().json("{\"count\":2}", true));
    }

    @Test
    void 알림이_없으면_0이다() throws Exception {
        unreadCount(meId).andExpect(jsonPath("$.count").value(0));
    }

    // ---------- PATCH /v1/notifications/{id}/read ----------

    @Test
    void 알림_하나를_읽음으로_바꾼다() throws Exception {
        long id = insertPostNotification(meId, "POST_CLOSED", 1L, false, null);
        long other = insertPostNotification(meId, "POST_CLOSED", 2L, false, null);

        read(meId, id).andExpect(status().isNoContent());

        assertThat(isRead(id)).isTrue();
        assertThat(isRead(other)).isFalse();
        unreadCount(meId).andExpect(jsonPath("$.count").value(1));
    }

    @Test
    void 이미_읽은_알림을_다시_읽어도_204다() throws Exception {
        long id = insertPostNotification(meId, "POST_CLOSED", 1L, true, null);

        read(meId, id).andExpect(status().isNoContent());
        assertThat(isRead(id)).isTrue();
    }

    @Test
    void 남의_알림이면_404_NOTIFICATION_NOT_FOUND이고_바뀌지_않는다() throws Exception {
        long others = insertPostNotification(otherId, "POST_CLOSED", 1L, false, null);

        read(meId, others).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOTIFICATION_NOT_FOUND"));
        assertThat(isRead(others)).isFalse();
    }

    @Test
    void 없는_알림이면_404_NOTIFICATION_NOT_FOUND() throws Exception {
        read(meId, Long.MAX_VALUE).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOTIFICATION_NOT_FOUND"));
    }

    @Test
    void 알림_번호가_숫자가_아니면_400() throws Exception {
        mvc.perform(patch("/v1/notifications/abc/read").header("Authorization", bearer(meId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    // ---------- POST /v1/notifications/read-all ----------

    @Test
    void 내_알림만_모두_읽음으로_바꾼다() throws Exception {
        long mine1 = insertPostNotification(meId, "POST_CLOSED", 1L, false, null);
        long mine2 = insertRequestNotification(meId, "MESSAGE_REQUEST_ACCEPTED", 9L, false);
        long others = insertPostNotification(otherId, "POST_CLOSED", 2L, false, null);

        readAll(meId).andExpect(status().isNoContent());

        assertThat(isRead(mine1)).isTrue();
        assertThat(isRead(mine2)).isTrue();
        assertThat(isRead(others)).isFalse();
        unreadCount(meId).andExpect(jsonPath("$.count").value(0));
        list(meId, "").andExpect(jsonPath("$.content[0].read").value(true));
    }

    @Test
    void 안_읽은_알림이_없어도_204다() throws Exception {
        readAll(meId).andExpect(status().isNoContent());
    }

    // ---------- 인증 ----------

    @Test
    void 토큰이_없으면_모두_401() throws Exception {
        for (var request : List.of(get("/v1/notifications"), get("/v1/notifications/unread-count"),
                patch("/v1/notifications/1/read"), post("/v1/notifications/read-all"))) {
            mvc.perform(request).andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        }
    }

    private long insertPostNotification(long userId, String type, Long postId, boolean read, String createdAt) {
        return insert(userId, type, postId, null, read, createdAt);
    }

    private long insertRequestNotification(long userId, String type, Long requestId, boolean read) {
        return insert(userId, type, null, requestId, read, null);
    }

    private long insert(long userId, String type, Long postId, Long requestId, boolean read, String createdAt) {
        GeneratedKeyHolder keys = new GeneratedKeyHolder();
        jdbc.update(con -> {
            var ps = con.prepareStatement("""
                    insert into notifications (user_id, type, title, body, post_id, request_id, ai_generated, is_read, created_at)
                    values (?, ?, ?, ?, ?, ?, false, ?, ?)
                    """, new String[] {"id"});
            ps.setLong(1, userId);
            ps.setString(2, type);
            ps.setString(3, type.equals("SCHEDULE_CHANGED") ? "일정이 바뀌었어요" : "제목");
            ps.setString(4, "본문");
            ps.setObject(5, postId);
            ps.setObject(6, requestId);
            ps.setBoolean(7, read);
            if (createdAt == null) {
                ps.setTimestamp(8, Timestamp.from(Instant.now()));
            } else {
                ps.setString(8, createdAt);
            }
            return ps;
        }, keys);
        return keys.getKey().longValue();
    }

    /** 요청과 테스트가 한 트랜잭션이라, 엔티티 변경을 DB에 내보낸 뒤 jdbc로 읽는다 */
    private boolean isRead(long id) {
        entityManager.flush();
        return Boolean.TRUE.equals(jdbc.queryForObject("select is_read from notifications where id = ?",
                Boolean.class, id));
    }

    private ResultActions list(long userId, String query) throws Exception {
        return mvc.perform(get("/v1/notifications" + query).header("Authorization", bearer(userId)));
    }

    private ResultActions unreadCount(long userId) throws Exception {
        return mvc.perform(get("/v1/notifications/unread-count").header("Authorization", bearer(userId)));
    }

    private ResultActions read(long userId, long id) throws Exception {
        return mvc.perform(patch("/v1/notifications/" + id + "/read").header("Authorization", bearer(userId)));
    }

    private ResultActions readAll(long userId) throws Exception {
        return mvc.perform(post("/v1/notifications/read-all").header("Authorization", bearer(userId)));
    }

    private String bearer(long userId) {
        return "Bearer " + tokenProvider.issueAccess(userId).value();
    }

    private static String body(ResultActions actions) throws Exception {
        return actions.andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
    }

    private static List<Long> ids(String json) {
        List<Number> ids = JsonPath.read(json, "$.content[*].notificationId");
        return ids.stream().map(Number::longValue).toList();
    }
}
