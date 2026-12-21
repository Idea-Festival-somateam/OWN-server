package com.example.own.block.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.support.UserRows;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * 같은 상대를 동시에 여러 번 차단할 때 (버튼 두 번 누름, 앱 재시도).
 * 유니크 제약에 걸린 요청도 500이 아니라 201과 먼저 저장된 차단을 받아야 하고, 차단은 한 줄만 남아야 한다.
 * <p>
 * 테스트 DB는 H2(MySQL 모드)라 락 동작이 MySQL과 다를 수 있다.
 */
@Tag("concurrency")
@SpringBootTest
class BlockConcurrencyTest {

    private static final int THREADS = 16;

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    JwtTokenProvider tokenProvider;

    MockMvc mockMvc;
    long meId;
    long targetId;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        meId = UserRows.insert(jdbc, "concurrent-blocker@example.com", "동시차단");
        targetId = UserRows.insert(jdbc, "concurrent-target@example.com", "동시상대");
    }

    @AfterEach
    void tearDown() {
        jdbc.update("delete from outbox_event where message like ?", blockedPayload());
        jdbc.update("delete from blocks where blocker_id in (?, ?)", meId, targetId);
        jdbc.update("delete from users where id in (?, ?)", meId, targetId);
    }

    @RepeatedTest(5)
    void 같은_차단을_동시에_보내도_모두_201이고_한_줄만_남는다() throws Exception {
        String token = "Bearer " + tokenProvider.issueAccess(meId).value();
        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        CountDownLatch ready = new CountDownLatch(THREADS);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<MockHttpServletResponse>> results = new ArrayList<>();
        for (int i = 0; i < THREADS; i++) {
            results.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                return mockMvc.perform(post("/v1/blocks").header("Authorization", token)
                                .contentType(MediaType.APPLICATION_JSON).content("{\"userId\":" + targetId + "}"))
                        .andReturn().getResponse();
            }));
        }
        ready.await();
        start.countDown();

        List<String> blockedAts = new ArrayList<>();
        for (Future<MockHttpServletResponse> result : results) {
            MockHttpServletResponse response = result.get(30, TimeUnit.SECONDS);
            String body = response.getContentAsString(StandardCharsets.UTF_8);
            assertThat(response.getStatus()).as(body).isEqualTo(201);
            assertThat(((Number) JsonPath.read(body, "$.userId")).longValue()).isEqualTo(targetId);
            blockedAts.add(JsonPath.read(body, "$.blockedAt"));
        }
        pool.shutdown();

        assertThat(jdbc.queryForObject("select count(*) from blocks where blocker_id = ? and blocked_id = ?",
                Integer.class, meId, targetId)).isEqualTo(1);
        assertThat(blockedAts).as("모두 같은 차단을 돌려준다").containsOnly(blockedAts.getFirst());
        // 유니크 제약에 걸린 요청의 이벤트는 차단 저장과 함께 되돌아가서, user.blocked는 하나만 남는다
        assertThat(jdbc.queryForObject("select count(*) from outbox_event where type = 'user.blocked' and message like ?",
                Integer.class, blockedPayload())).isEqualTo(1);
    }

    private String blockedPayload() {
        return "%\"payload\":{\"blockerId\":" + meId + ",\"blockedId\":" + targetId + "}%";
    }
}
