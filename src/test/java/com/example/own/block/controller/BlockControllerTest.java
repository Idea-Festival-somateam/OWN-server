package com.example.own.block.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.global.paging.IdCursor;
import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.support.UserRows;
import com.jayway.jsonpath.JsonPath;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** contracts/api/05-mypage-notification.md의 POST·GET /v1/blocks, DELETE /v1/blocks/{userId} (PRD FR-SAFE-02, BR-25). */
@SpringBootTest
@Transactional
class BlockControllerTest {

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    JwtTokenProvider tokenProvider;

    MockMvc mockMvc;
    long meId;
    long targetId;
    /** 이 테스트가 시작하기 전 outbox_event의 마지막 id. 다른 테스트가 남긴 행은 보지 않는다 */
    long outboxBaseline;

    @BeforeEach
    void setUp() {
        outboxBaseline = jdbc.queryForObject("select coalesce(max(id), 0) from outbox_event", Long.class);
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        meId = UserRows.insert(jdbc, "me@example.com", "나");
        targetId = UserRows.insert(jdbc, "smash@example.com", "스매시");
    }

    // ---------- POST /v1/blocks ----------

    @Test
    void 차단하면_201과_상대_정보_차단_시각을_준다() throws Exception {
        block(meId, targetId)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.userId").value(targetId))
                .andExpect(jsonPath("$.nickname").value("스매시"))
                .andExpect(jsonPath("$.profileImageUrl").isEmpty())
                // 서울 시간, 초 단위 (계약 예시 2026-12-17T21:00:00+09:00)
                .andExpect(jsonPath("$.blockedAt").value(org.hamcrest.Matchers.matchesPattern(
                        "\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\+09:00")));

        assertThat(count(meId, targetId)).isEqualTo(1);
    }

    @Test
    void 응답은_계약의_네_필드만_있다() throws Exception {
        jdbc.update("update users set profile_image_url = 'https://cdn.example.com/p.png' where id = ?", targetId);
        String blockedAt = JsonPath.read(body(block(meId, targetId)), "$.blockedAt");

        block(meId, targetId).andExpect(content().json("""
                { "userId": %d, "nickname": "스매시", "profileImageUrl": "https://cdn.example.com/p.png",
                  "blockedAt": "%s" }
                """.formatted(targetId, blockedAt), JsonCompareMode.STRICT));
    }

    @Test
    void 이미_차단했으면_같은_결과를_주고_한_번만_저장된다() throws Exception {
        jdbc.update("insert into blocks (blocker_id, blocked_id, blocked_at) values (?, ?, '2026-12-17 12:00:00+00:00')",
                meId, targetId);

        block(meId, targetId)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.blockedAt").value("2026-12-17T21:00:00+09:00"));
        block(meId, targetId).andExpect(jsonPath("$.blockedAt").value("2026-12-17T21:00:00+09:00"));

        assertThat(count(meId, targetId)).isEqualTo(1);
    }

    @Test
    void 서로_차단하면_따로_저장된다() throws Exception {
        block(meId, targetId).andExpect(status().isCreated());
        block(targetId, meId).andExpect(status().isCreated()).andExpect(jsonPath("$.userId").value(meId));

        assertThat(count(meId, targetId)).isEqualTo(1);
        assertThat(count(targetId, meId)).isEqualTo(1);
    }

    @Test
    void 자기_자신이면_400_CANNOT_BLOCK_SELF() throws Exception {
        block(meId, meId)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CANNOT_BLOCK_SELF"));
        assertThat(count(meId, meId)).isZero();
    }

    @Test
    void 없는_사용자면_404_USER_NOT_FOUND() throws Exception {
        block(meId, 999_999L)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
    }

    @Test
    void 토큰의_회원이_DB에_없으면_404_USER_NOT_FOUND() throws Exception {
        block(999_999L, targetId)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
    }

    @Test
    void userId가_없거나_숫자가_아니면_400_INVALID_REQUEST() throws Exception {
        for (String body : List.of("{}", "{\"userId\":null}", "{\"userId\":\"abc\"}", "{userId:")) {
            mockMvc.perform(post("/v1/blocks").header("Authorization", bearer(meId))
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        }
    }

    // ---------- GET /v1/blocks ----------

    @Test
    void 목록은_최근에_차단한_순이고_내가_차단한_사람만_있다() throws Exception {
        long a = UserRows.insert(jdbc, "a@example.com", "에이");
        long b = UserRows.insert(jdbc, "b@example.com", "비");
        block(meId, targetId);
        block(meId, a);
        block(meId, b);
        block(a, meId); // 나를 차단한 것은 내 목록에 없다

        list(meId, null, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(3))
                .andExpect(jsonPath("$.content[0].userId").value(b))
                .andExpect(jsonPath("$.content[1].userId").value(a))
                .andExpect(jsonPath("$.content[2].userId").value(targetId))
                .andExpect(jsonPath("$.content[0].nickname").value("비"))
                .andExpect(jsonPath("$.nextCursor").isEmpty())
                .andExpect(jsonPath("$.hasNext").value(false));
    }

    @Test
    void 커서로_끝까지_넘기면_빠짐없이_한_번씩_나온다() throws Exception {
        List<Long> blocked = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            long id = UserRows.insert(jdbc, "u" + i + "@example.com", "사람" + i);
            block(meId, id);
            blocked.add(0, id); // 최근 순
        }

        List<Long> seen = new ArrayList<>();
        String cursor = null;
        List<Boolean> hasNexts = new ArrayList<>();
        do {
            String json = body(list(meId, cursor, "2").andExpect(status().isOk()));
            List<Number> ids = JsonPath.read(json, "$.content[*].userId");
            ids.forEach(n -> seen.add(n.longValue()));
            cursor = JsonPath.read(json, "$.nextCursor");
            hasNexts.add(JsonPath.read(json, "$.hasNext"));
        } while (cursor != null);

        assertThat(seen).containsExactlyElementsOf(blocked);
        assertThat(hasNexts).containsExactly(true, true, false);
    }

    @Test
    void 딱_size만큼이면_다음이_없다() throws Exception {
        block(meId, targetId);

        list(meId, null, "1")
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.hasNext").value(false))
                .andExpect(jsonPath("$.nextCursor").isEmpty());
    }

    @Test
    void 차단한_사람이_없으면_빈_목록이다() throws Exception {
        list(meId, null, null)
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        { "content": [], "nextCursor": null, "hasNext": false }
                        """, JsonCompareMode.STRICT));
    }

    @Test
    void size는_기본_20이고_50까지_된다() throws Exception {
        for (int i = 0; i < 21; i++) {
            long id = UserRows.insert(jdbc, "s" + i + "@example.com", "사이즈" + i);
            block(meId, id);
        }
        list(meId, null, null).andExpect(jsonPath("$.content.length()").value(20)).andExpect(jsonPath("$.hasNext").value(true));
        list(meId, null, "50").andExpect(jsonPath("$.content.length()").value(21)).andExpect(jsonPath("$.hasNext").value(false));
    }

    @Test
    void size가_1보다_작거나_50보다_크면_400_INVALID_REQUEST() throws Exception {
        for (String size : List.of("0", "-1", "51", "abc")) {
            list(meId, null, size)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        }
    }

    @Test
    void 서버가_만든_커서가_아니면_400_INVALID_REQUEST() throws Exception {
        list(meId, "not-a-cursor!", null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    void 다른_사람의_커서를_써도_내_목록만_나온다() throws Exception {
        long a = UserRows.insert(jdbc, "a@example.com", "에이");
        block(a, targetId);
        block(meId, targetId);

        list(meId, IdCursor.encode(Long.MAX_VALUE / 10), null)
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].userId").value(targetId));
    }

    // ---------- DELETE /v1/blocks/{userId} ----------

    @Test
    void 해제하면_204이고_목록에서_빠진다() throws Exception {
        block(meId, targetId);

        unblock(meId, targetId).andExpect(status().isNoContent()).andExpect(content().string(""));

        assertThat(count(meId, targetId)).isZero();
        list(meId, null, null).andExpect(jsonPath("$.content").isEmpty());
    }

    @Test
    void 내_차단만_풀고_상대의_차단은_그대로_둔다() throws Exception {
        block(meId, targetId);
        block(targetId, meId);

        unblock(meId, targetId).andExpect(status().isNoContent());

        assertThat(count(meId, targetId)).isZero();
        assertThat(count(targetId, meId)).isEqualTo(1);
    }

    @Test
    void 차단하지_않은_상대_없는_사용자_자기_자신이어도_204() throws Exception {
        unblock(meId, targetId).andExpect(status().isNoContent());
        unblock(meId, 999_999L).andExpect(status().isNoContent());
        unblock(meId, meId).andExpect(status().isNoContent());
    }

    @Test
    void 해제한_뒤_다시_차단할_수_있다() throws Exception {
        block(meId, targetId);
        unblock(meId, targetId);

        block(meId, targetId).andExpect(status().isCreated());
        assertThat(count(meId, targetId)).isEqualTo(1);
    }

    @Test
    void 경로의_userId가_숫자가_아니면_400_INVALID_REQUEST() throws Exception {
        mockMvc.perform(delete("/v1/blocks/abc").header("Authorization", bearer(meId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    // ---------- 이벤트 (contracts/api/07-server-to-server.md) ----------

    @Test
    void 차단하면_user_blocked가_Outbox에_하나_저장된다() throws Exception {
        block(meId, targetId).andExpect(status().isCreated());

        List<String> messages = events("user.blocked", meId, targetId);
        assertThat(messages).hasSize(1);
        String message = messages.getFirst();
        assertThat((String) JsonPath.read(message, "$.type")).isEqualTo("user.blocked");
        assertThat((Integer) JsonPath.read(message, "$.version")).isEqualTo(1);
        assertThat((String) JsonPath.read(message, "$.eventId")).matches("[0-9a-f-]{36}");
        assertThat((String) JsonPath.read(message, "$.occurredAt")).endsWith("+09:00");
        assertThat(((Number) JsonPath.read(message, "$.payload.blockerId")).longValue()).isEqualTo(meId);
        assertThat(((Number) JsonPath.read(message, "$.payload.blockedId")).longValue()).isEqualTo(targetId);
        assertThat((Map<?, ?>) JsonPath.read(message, "$.payload")).hasSize(2);
    }

    @Test
    void 이미_차단했으면_user_blocked를_다시_보내지_않는다() throws Exception {
        block(meId, targetId);
        block(meId, targetId).andExpect(status().isCreated());

        assertThat(events("user.blocked", meId, targetId)).hasSize(1);
    }

    @Test
    void 서로_차단하면_방향마다_user_blocked가_하나씩이다() throws Exception {
        block(meId, targetId);
        block(targetId, meId);

        assertThat(events("user.blocked", meId, targetId)).hasSize(1);
        assertThat(events("user.blocked", targetId, meId)).hasSize(1);
    }

    @Test
    void 차단이_거절되면_이벤트가_없다() throws Exception {
        block(meId, meId).andExpect(status().isBadRequest());
        block(meId, 999_999L).andExpect(status().isNotFound());
        block(999_999L, targetId).andExpect(status().isNotFound());

        assertThat(countEvents()).isZero();
    }

    @Test
    void 해제하면_user_unblocked가_Outbox에_하나_저장된다() throws Exception {
        block(meId, targetId);

        unblock(meId, targetId).andExpect(status().isNoContent());

        List<String> messages = events("user.unblocked", meId, targetId);
        assertThat(messages).hasSize(1);
        assertThat((String) JsonPath.read(messages.getFirst(), "$.type")).isEqualTo("user.unblocked");
        assertThat((Map<?, ?>) JsonPath.read(messages.getFirst(), "$.payload")).hasSize(2);
    }

    @Test
    void 차단하지_않은_상대를_해제하면_204지만_user_unblocked는_없다() throws Exception {
        unblock(meId, targetId).andExpect(status().isNoContent());
        unblock(meId, 999_999L).andExpect(status().isNoContent());
        unblock(meId, meId).andExpect(status().isNoContent());

        assertThat(countEvents()).isZero();
    }

    @Test
    void 두_번_해제하면_user_unblocked는_한_번이다() throws Exception {
        block(meId, targetId);
        unblock(meId, targetId);
        unblock(meId, targetId).andExpect(status().isNoContent());

        assertThat(events("user.unblocked", meId, targetId)).hasSize(1);
    }

    @Test
    void 상대가_나를_차단한_것만_있으면_내_해제는_이벤트가_없다() throws Exception {
        block(targetId, meId);

        unblock(meId, targetId).andExpect(status().isNoContent());

        assertThat(events("user.unblocked", meId, targetId)).isEmpty();
        assertThat(events("user.unblocked", targetId, meId)).isEmpty();
    }

    @Test
    void 해제한_뒤_다시_차단하면_user_blocked를_또_보낸다() throws Exception {
        block(meId, targetId);
        unblock(meId, targetId);
        block(meId, targetId);

        assertThat(events("user.blocked", meId, targetId)).hasSize(2);
        assertThat(events("user.unblocked", meId, targetId)).hasSize(1);
    }

    // ---------- 권한 ----------

    @Test
    void 토큰이_없으면_셋_다_401_UNAUTHORIZED() throws Exception {
        mockMvc.perform(post("/v1/blocks").contentType(MediaType.APPLICATION_JSON).content("{\"userId\":" + targetId + "}"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        mockMvc.perform(get("/v1/blocks"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        mockMvc.perform(delete("/v1/blocks/" + targetId))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        assertThat(count(meId, targetId)).isZero();
        assertThat(countEvents()).isZero();
    }

    @Test
    void 본문에_다른_blocker를_넣어도_토큰의_회원으로_차단한다() throws Exception {
        long other = UserRows.insert(jdbc, "other@example.com", "다른사람");

        mockMvc.perform(post("/v1/blocks").header("Authorization", bearer(meId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"blockerId\":" + other + ",\"userId\":" + targetId + "}"))
                .andExpect(status().isCreated());

        assertThat(count(meId, targetId)).isEqualTo(1);
        assertThat(count(other, targetId)).isZero();
    }

    private ResultActions block(long blocker, long target) throws Exception {
        return mockMvc.perform(post("/v1/blocks").header("Authorization", bearer(blocker))
                .contentType(MediaType.APPLICATION_JSON).content("{\"userId\":" + target + "}"));
    }

    private ResultActions list(long user, String cursor, String size) throws Exception {
        var request = get("/v1/blocks").header("Authorization", bearer(user));
        if (cursor != null) {
            request.param("cursor", cursor);
        }
        if (size != null) {
            request.param("size", size);
        }
        return mockMvc.perform(request);
    }

    private ResultActions unblock(long blocker, long target) throws Exception {
        return mockMvc.perform(delete("/v1/blocks/" + target).header("Authorization", bearer(blocker)));
    }

    private String bearer(long userId) {
        return "Bearer " + tokenProvider.issueAccess(userId).value();
    }

    private static String body(ResultActions actions) throws Exception {
        return actions.andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
    }

    /** 이 테스트에서 생긴 두 사람 사이의 차단 이벤트 JSON (blocker → blocked 방향) */
    private List<String> events(String type, long blockerId, long blockedId) {
        return jdbc.queryForList("select message from outbox_event where id > ? and type = ? order by id",
                        String.class, outboxBaseline, type).stream()
                .filter(message -> ((Number) JsonPath.read(message, "$.payload.blockerId")).longValue() == blockerId
                        && ((Number) JsonPath.read(message, "$.payload.blockedId")).longValue() == blockedId)
                .toList();
    }

    /** 이 테스트에서 생긴 차단 이벤트 수 (누구 것이든) */
    private int countEvents() {
        return jdbc.queryForObject(
                "select count(*) from outbox_event where id > ? and type in ('user.blocked', 'user.unblocked')",
                Integer.class, outboxBaseline);
    }

    private int count(long blocker, long blocked) {
        return jdbc.queryForObject("select count(*) from blocks where blocker_id = ? and blocked_id = ?",
                Integer.class, blocker, blocked);
    }
}
