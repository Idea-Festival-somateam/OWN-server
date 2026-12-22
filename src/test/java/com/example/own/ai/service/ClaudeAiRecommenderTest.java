package com.example.own.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.post.domain.PostConditions;
import com.example.own.user.domain.Region;
import com.example.own.user.domain.Sport;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** 진짜 Claude 대신 가짜 HTTP 서버를 세워서 성공과 모든 실패(FR-AI-03)를 확인한다. */
class ClaudeAiRecommenderTest {

    HttpServer server;
    final AtomicInteger calls = new AtomicInteger();
    final AtomicReference<String> requestBody = new AtomicReference<>();
    final AtomicReference<String> apiKeyHeader = new AtomicReference<>();
    volatile int status = 200;
    volatile String body = "";
    volatile long delayMillis = 0;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/messages", exchange -> {
            calls.incrementAndGet();
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            apiKeyHeader.set(exchange.getRequestHeaders().getFirst("Authorization"));
            try {
                Thread.sleep(delayMillis);
            } catch (InterruptedException ignored) {
                // 클라이언트가 끊으면 그냥 끝낸다
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            try {
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(status, bytes.length);
                exchange.getResponseBody().write(bytes);
            } catch (IOException ignored) {
                // 타임아웃으로 클라이언트가 먼저 끊은 경우
            } finally {
                exchange.close();
            }
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private ClaudeAiRecommender recommender(Duration timeout) {
        return new ClaudeAiRecommender("test-key-123", "claude-sonnet-5-5", timeout,
                "http://127.0.0.1:" + server.getAddress().getPort());
    }

    private static List<AiRecommender.Candidate> candidates() {
        Instant start = Instant.parse("2026-12-30T05:00:00Z");
        return List.of(new AiRecommender.Candidate(5, "제목", Sport.RUNNING, null, Region.DONG_GU, "공원", start,
                start.plus(Duration.ofHours(1)), 4, 1, PostConditions.NONE, "설명"));
    }

    private static String message(String text, String stopReason) {
        return "{\"id\":\"msg_1\",\"type\":\"message\",\"role\":\"assistant\",\"model\":\"claude-sonnet-5-5\","
                + "\"content\":[{\"type\":\"text\",\"text\":" + quote(text) + "}],\"stop_reason\":\"" + stopReason
                + "\",\"stop_sequence\":null,\"usage\":{\"input_tokens\":10,\"output_tokens\":10}}";
    }

    private static String quote(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    private void assertFails(ErrorCode expected) {
        assertThatThrownBy(() -> recommender(Duration.ofSeconds(5)).choose("추천", candidates()))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.errorCode()).isEqualTo(expected));
    }

    @Test
    void 정상_응답이면_reply와_고른_글을_돌려준다() {
        body = message("{\"reply\":\"이 모임 어때요?\",\"recommendations\":[{\"postId\":5,\"reason\":\"가까워요\"}]}", "end_turn");

        AiRecommender.Selection selection = recommender(Duration.ofSeconds(5)).choose("추천", candidates());

        assertThat(selection.reply()).isEqualTo("이 모임 어때요?");
        assertThat(selection.picks()).containsExactly(new AiRecommender.Pick(5, "가까워요"));
    }

    @Test
    void 요청에_모델_키_후보와_사용자의_말이_들어가고_재시도하지_않는다() {
        body = message("{\"reply\":\"r\",\"recommendations\":[]}", "end_turn");

        recommender(Duration.ofSeconds(5)).choose("달리기 하고 싶어요", candidates());

        assertThat(calls.get()).isEqualTo(1);
        // SDK는 키를 Authorization: Bearer 로 보낸다
        assertThat(apiKeyHeader.get()).isEqualTo("Bearer test-key-123");
        assertThat(requestBody.get()).contains("claude-sonnet-5-5", "[postId=5]", "달리기 하고 싶어요");
    }

    @Test
    void 추천이_빈_배열이어도_정상이다() {
        body = message("{\"reply\":\"맞는 모임이 없어요\",\"recommendations\":[]}", "end_turn");

        AiRecommender.Selection selection = recommender(Duration.ofSeconds(5)).choose("추천", candidates());

        assertThat(selection.picks()).isEmpty();
    }

    @Test
    void 응답이_늦으면_AI_TIMEOUT() {
        delayMillis = 3000;
        body = message("{\"reply\":\"r\",\"recommendations\":[]}", "end_turn");

        assertThatThrownBy(() -> recommender(Duration.ofMillis(500)).choose("추천", candidates()))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.AI_TIMEOUT));
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void Claude가_504를_주면_AI_TIMEOUT() {
        status = 504;
        body = "{\"type\":\"error\",\"error\":{\"type\":\"timeout_error\",\"message\":\"x\"}}";

        assertFails(ErrorCode.AI_TIMEOUT);
    }

    @Test
    void 장애_과부하_사용량_제한_키_오류는_AI_UNAVAILABLE() {
        for (int code : new int[] {500, 502, 503, 529, 429, 401, 403, 400, 404}) {
            status = code;
            body = "{\"type\":\"error\",\"error\":{\"type\":\"api_error\",\"message\":\"x\"}}";
            assertFails(ErrorCode.AI_UNAVAILABLE);
        }
    }

    @Test
    void 연결할_수_없으면_AI_UNAVAILABLE() {
        ClaudeAiRecommender down = new ClaudeAiRecommender("k", "claude-sonnet-5-5", Duration.ofSeconds(2),
                "http://127.0.0.1:1");

        assertThatThrownBy(() -> down.choose("추천", candidates())).isInstanceOfSatisfying(BusinessException.class,
                e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.AI_UNAVAILABLE));
    }

    @Test
    void 본문이_비어_있으면_AI_UNAVAILABLE() {
        body = "";

        assertFails(ErrorCode.AI_UNAVAILABLE);
    }

    @Test
    void 글_블록이_없으면_AI_UNAVAILABLE() {
        body = "{\"id\":\"msg_1\",\"type\":\"message\",\"role\":\"assistant\",\"model\":\"claude-sonnet-5-5\","
                + "\"content\":[],\"stop_reason\":\"end_turn\",\"stop_sequence\":null,"
                + "\"usage\":{\"input_tokens\":1,\"output_tokens\":0}}";

        assertFails(ErrorCode.AI_UNAVAILABLE);
    }

    @Test
    void 글이_JSON이_아니면_AI_UNAVAILABLE() {
        body = message("추천해 드릴게요! 5번 글이 좋아요.", "end_turn");

        assertFails(ErrorCode.AI_UNAVAILABLE);
    }

    @Test
    void 글이_빈_문자열이면_AI_UNAVAILABLE() {
        body = message("", "end_turn");

        assertFails(ErrorCode.AI_UNAVAILABLE);
    }

    @Test
    void 답이_max_tokens에서_잘려_JSON이_깨지면_AI_UNAVAILABLE() {
        body = message("{\"reply\":\"잘린 답", "max_tokens");

        assertFails(ErrorCode.AI_UNAVAILABLE);
    }

    @Test
    void Claude가_답을_거절하면_AI_UNAVAILABLE() {
        body = message("{\"reply\":\"r\",\"recommendations\":[]}", "refusal");

        assertFails(ErrorCode.AI_UNAVAILABLE);
    }
}
