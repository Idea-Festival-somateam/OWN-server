package com.example.own.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.post.domain.PostConditions;
import com.example.own.support.GwangjuRegions;
import com.example.own.user.domain.Sport;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** 진짜 Gemini 대신 가짜 HTTP 서버를 세워서 성공과 모든 실패(FR-AI-03)를 확인한다. */
class GeminiAiRecommenderTest {

    static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-23T11:00:00Z"), ZoneOffset.UTC);

    HttpServer server;
    final AtomicInteger calls = new AtomicInteger();
    final AtomicReference<String> requestBody = new AtomicReference<>();
    final AtomicReference<String> requestPath = new AtomicReference<>();
    final AtomicReference<String> requestQuery = new AtomicReference<>();
    final AtomicReference<String> apiKeyHeader = new AtomicReference<>();
    volatile int status = 200;
    volatile String body = "";
    volatile long delayMillis = 0;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            calls.incrementAndGet();
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            requestPath.set(exchange.getRequestURI().getPath());
            requestQuery.set(exchange.getRequestURI().getQuery());
            apiKeyHeader.set(exchange.getRequestHeaders().getFirst("x-goog-api-key"));
            try {
                Thread.sleep(delayMillis);
            } catch (InterruptedException ignored) {
                // 클라이언트가 끊으면 그냥 끝낸다
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            try {
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
                if (bytes.length > 0) {
                    exchange.getResponseBody().write(bytes);
                }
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

    private GeminiAiRecommender recommender(Duration timeout) {
        return new GeminiAiRecommender("test-key-123", "gemini-test", timeout, CLOCK,
                "http://127.0.0.1:" + server.getAddress().getPort());
    }

    private static List<AiRecommender.Candidate> candidates() {
        Instant start = Instant.parse("2026-12-30T05:00:00Z");
        return List.of(new AiRecommender.Candidate(5, "제목", Sport.RUNNING, null, GwangjuRegions.DONG_GU, "공원", start,
                start.plus(Duration.ofHours(1)), 4, 1, PostConditions.NONE, "설명"));
    }

    /** Gemini 응답 모양: candidates[0].content.parts[].text 에 JSON 문자열이 든다 */
    private static String reply(String text, String finishReason) {
        return "{\"candidates\":[{\"content\":{\"role\":\"model\",\"parts\":[{\"text\":" + quote(text)
                + "}]},\"finishReason\":\"" + finishReason + "\"}],\"usageMetadata\":{\"promptTokenCount\":10}}";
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
        body = reply("{\"reply\":\"이 모임 어때요?\",\"recommendations\":[{\"postId\":5,\"reason\":\"가까워요\"}]}", "STOP");

        AiRecommender.Selection selection = recommender(Duration.ofSeconds(5)).choose("추천", candidates());

        assertThat(selection.reply()).isEqualTo("이 모임 어때요?");
        assertThat(selection.picks()).containsExactly(new AiRecommender.Pick(5, "가까워요"));
    }

    @Test
    void 요청의_주소_키_본문_형식과_후보_사용자의_말이_맞고_재시도하지_않는다() {
        body = reply("{\"reply\":\"r\",\"recommendations\":[]}", "STOP");

        recommender(Duration.ofSeconds(5)).choose("달리기 하고 싶어요", candidates());

        assertThat(calls.get()).isEqualTo(1);
        assertThat(requestPath.get()).isEqualTo("/v1beta/models/gemini-test:generateContent");
        // 키는 헤더로만 보낸다. 주소(로그에 남을 수 있다)에는 넣지 않는다
        assertThat(apiKeyHeader.get()).isEqualTo("test-key-123");
        assertThat(requestQuery.get()).isNull();
        assertThat(requestPath.get()).doesNotContain("test-key-123");
        assertThat(requestBody.get()).contains("systemInstruction", "\"responseMimeType\":\"application/json\"",
                "responseSchema", "2026년 12월 23일(수) 20:00", "[postId=5]", "달리기 하고 싶어요", "\"role\":\"user\"");
    }

    @Test
    void 추천이_빈_배열이어도_정상이다() {
        body = reply("{\"reply\":\"맞는 모임이 없어요\",\"recommendations\":[]}", "STOP");

        assertThat(recommender(Duration.ofSeconds(5)).choose("추천", candidates()).picks()).isEmpty();
    }

    @Test
    void 생각_조각은_건너뛰고_답_조각만_이어_읽는다() {
        body = "{\"candidates\":[{\"content\":{\"parts\":[{\"thought\":true,\"text\":\"음...\"},"
                + "{\"text\":\"{\\\"reply\\\":\\\"안녕\\\",\"},{\"text\":\"\\\"recommendations\\\":[]}\"}]},"
                + "\"finishReason\":\"STOP\"}]}";

        assertThat(recommender(Duration.ofSeconds(5)).choose("추천", candidates()).reply()).isEqualTo("안녕");
    }

    @Test
    void 형식이_틀린_추천_한_건은_버리고_나머지는_받는다() {
        body = reply("{\"reply\":\"r\",\"recommendations\":[{\"postId\":\"five\",\"reason\":\"x\"},"
                + "{\"postId\":5,\"reason\":\"좋아요\"},{\"postId\":6}]}", "STOP");

        assertThat(recommender(Duration.ofSeconds(5)).choose("추천", candidates()).picks())
                .containsExactly(new AiRecommender.Pick(5, "좋아요"));
    }

    @Test
    void 응답이_늦으면_AI_TIMEOUT() {
        delayMillis = 3000;
        body = reply("{\"reply\":\"r\",\"recommendations\":[]}", "STOP");

        assertThatThrownBy(() -> recommender(Duration.ofMillis(500)).choose("추천", candidates()))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.AI_TIMEOUT));
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void Gemini가_504나_408을_주면_AI_TIMEOUT() {
        for (int code : new int[] {504, 408}) {
            status = code;
            body = "{\"error\":{\"code\":" + code + ",\"message\":\"x\",\"status\":\"DEADLINE_EXCEEDED\"}}";
            assertFails(ErrorCode.AI_TIMEOUT);
        }
    }

    @Test
    void 장애_과부하_사용량_제한_키_오류는_AI_UNAVAILABLE() {
        for (int code : new int[] {500, 502, 503, 429, 401, 403, 400, 404}) {
            status = code;
            body = "{\"error\":{\"code\":" + code + ",\"message\":\"x\"}}";
            assertFails(ErrorCode.AI_UNAVAILABLE);
        }
    }

    @Test
    void 연결할_수_없으면_AI_UNAVAILABLE() {
        GeminiAiRecommender down = new GeminiAiRecommender("k", "gemini-test", Duration.ofSeconds(2), CLOCK,
                "http://127.0.0.1:1");

        assertThatThrownBy(() -> down.choose("추천", candidates())).isInstanceOfSatisfying(BusinessException.class,
                e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.AI_UNAVAILABLE));
    }

    @Test
    void 본문이_비어_있거나_JSON이_아니면_AI_UNAVAILABLE() {
        body = "";
        assertFails(ErrorCode.AI_UNAVAILABLE);
        body = "<html>bad gateway</html>";
        assertFails(ErrorCode.AI_UNAVAILABLE);
    }

    @Test
    void 후보나_글_조각이_없으면_AI_UNAVAILABLE() {
        body = "{\"candidates\":[]}";
        assertFails(ErrorCode.AI_UNAVAILABLE);
        body = "{\"candidates\":[{\"content\":{\"parts\":[]},\"finishReason\":\"STOP\"}]}";
        assertFails(ErrorCode.AI_UNAVAILABLE);
        body = "{}";
        assertFails(ErrorCode.AI_UNAVAILABLE);
    }

    @Test
    void 글이_JSON이_아니거나_비었으면_AI_UNAVAILABLE() {
        body = reply("추천해 드릴게요! 5번 글이 좋아요.", "STOP");
        assertFails(ErrorCode.AI_UNAVAILABLE);
        body = reply("", "STOP");
        assertFails(ErrorCode.AI_UNAVAILABLE);
    }

    @Test
    void 필수_필드가_없거나_타입이_틀리면_AI_UNAVAILABLE() {
        body = reply("{\"recommendations\":[]}", "STOP");
        assertFails(ErrorCode.AI_UNAVAILABLE);
        body = reply("{\"reply\":\"r\"}", "STOP");
        assertFails(ErrorCode.AI_UNAVAILABLE);
        body = reply("{\"reply\":123,\"recommendations\":[]}", "STOP");
        assertFails(ErrorCode.AI_UNAVAILABLE);
        body = reply("{\"reply\":\"r\",\"recommendations\":\"none\"}", "STOP");
        assertFails(ErrorCode.AI_UNAVAILABLE);
        body = reply("[1,2,3]", "STOP");
        assertFails(ErrorCode.AI_UNAVAILABLE);
    }

    @Test
    void 답이_토큰_한도에서_잘리면_AI_UNAVAILABLE() {
        body = reply("{\"reply\":\"잘린 답", "MAX_TOKENS");

        assertFails(ErrorCode.AI_UNAVAILABLE);
    }

    @Test
    void 안전_장치가_막으면_AI_UNAVAILABLE() {
        body = reply("{\"reply\":\"r\",\"recommendations\":[]}", "SAFETY");
        assertFails(ErrorCode.AI_UNAVAILABLE);
        body = "{\"promptFeedback\":{\"blockReason\":\"PROHIBITED_CONTENT\"}}";
        assertFails(ErrorCode.AI_UNAVAILABLE);
    }

    @Test
    void API_키가_비어_있으면_호출하지_않고_AI_UNAVAILABLE() {
        GeminiAiRecommender noKey = new GeminiAiRecommender(" ".strip(), "gemini-test", Duration.ofSeconds(5), CLOCK,
                "http://127.0.0.1:" + server.getAddress().getPort());

        assertThatThrownBy(() -> noKey.choose("추천", candidates())).isInstanceOfSatisfying(BusinessException.class,
                e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.AI_UNAVAILABLE));
        assertThat(calls.get()).isZero();
    }
}
