package com.example.own.internal;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.internal.security.InternalTokenFilter;
import com.example.own.support.UserRows;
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

/** GET /internal/v1/direct-chat/permission (contracts/api/07-server-to-server.md, PRD BR-20, BR-25). */
@SpringBootTest
@Transactional
class InternalDirectChatPermissionTest {

    static final String TOKEN = "test-internal-token";
    static final long MISSING_ID = Long.MAX_VALUE;

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    JwtTokenProvider tokenProvider;

    MockMvc mvc;
    long aliceId;
    long bobId;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        aliceId = UserRows.insert(jdbc, "앨리스");
        bobId = UserRows.insert(jdbc, "밥");
    }

    @Test
    void 차단_관계가_없으면_allowed_true이고_reason은_null() throws Exception {
        permission(aliceId, bobId).andExpect(status().isOk())
                .andExpect(content().json("{\"allowed\":true,\"reason\":null,\"timeoutUntil\":null}", true));
    }

    @Test
    void 요청한_쪽이_차단했으면_BLOCKED() throws Exception {
        block(aliceId, bobId);

        permission(aliceId, bobId).andExpect(content().json("{\"allowed\":false,\"reason\":\"BLOCKED\",\"timeoutUntil\":null}", true));
    }

    @Test
    void 상대가_차단했어도_BLOCKED() throws Exception {
        block(bobId, aliceId);

        permission(aliceId, bobId).andExpect(content().json("{\"allowed\":false,\"reason\":\"BLOCKED\",\"timeoutUntil\":null}", true));
        permission(bobId, aliceId).andExpect(jsonPath("$.reason").value("BLOCKED"));
    }

    @Test
    void 차단을_풀면_바로_다시_허용된다() throws Exception {
        block(aliceId, bobId);
        permission(aliceId, bobId).andExpect(jsonPath("$.allowed").value(false));

        jdbc.update("delete from blocks where blocker_id = ? and blocked_id = ?", aliceId, bobId);

        permission(aliceId, bobId).andExpect(jsonPath("$.allowed").value(true));
    }

    @Test
    void 어느_한쪽이_없는_회원이면_USER_WITHDRAWN() throws Exception {
        permission(aliceId, MISSING_ID)
                .andExpect(status().isOk())
                .andExpect(content().json("{\"allowed\":false,\"reason\":\"USER_WITHDRAWN\",\"timeoutUntil\":null}", true));
        permission(MISSING_ID, aliceId).andExpect(jsonPath("$.reason").value("USER_WITHDRAWN"));
        permission(MISSING_ID, MISSING_ID - 1).andExpect(jsonPath("$.reason").value("USER_WITHDRAWN"));
    }

    @Test
    void 자기_자신이면_허용으로_답한다() throws Exception {
        // 자기 자신에게 보내는 요청은 Nest가 CANNOT_REQUEST_SELF로 거른다 (06-chat.md)
        permission(aliceId, aliceId).andExpect(content().json("{\"allowed\":true,\"reason\":null,\"timeoutUntil\":null}", true));
    }

    @Test
    void 쿼리가_빠지거나_숫자가_아니면_400_INVALID_REQUEST() throws Exception {
        for (String query : new String[] {"?userId=" + aliceId, "?targetUserId=" + bobId, "",
                "?userId=abc&targetUserId=" + bobId}) {
            mvc.perform(get("/internal/v1/direct-chat/permission" + query).header(InternalTokenFilter.HEADER, TOKEN))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        }
    }

    @Test
    void 내부_토큰이_없거나_틀리면_401() throws Exception {
        String url = "/internal/v1/direct-chat/permission?userId=" + aliceId + "&targetUserId=" + bobId;
        mvc.perform(get(url)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        mvc.perform(get(url).header(InternalTokenFilter.HEADER, "wrong")).andExpect(status().isUnauthorized());
        // 사용자 Access 토큰으로는 부를 수 없다
        mvc.perform(get(url).header("Authorization", "Bearer " + tokenProvider.issueAccess(aliceId).value()))
                .andExpect(status().isUnauthorized());
    }

    private void block(long blockerId, long blockedId) {
        jdbc.update("insert into blocks (blocker_id, blocked_id, blocked_at) values (?, ?, '2026-12-17 12:00:00+00:00')",
                blockerId, blockedId);
    }

    private ResultActions permission(long userId, long targetUserId) throws Exception {
        return mvc.perform(get("/internal/v1/direct-chat/permission")
                .param("userId", String.valueOf(userId)).param("targetUserId", String.valueOf(targetUserId))
                .header(InternalTokenFilter.HEADER, TOKEN));
    }
}
