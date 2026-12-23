package com.example.own.moderation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.own.global.claude.ClaudeClient;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.moderation.domain.ModerationCategory;
import com.example.own.support.FakeClaudeServer;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** 진짜 Claude 대신 가짜 HTTP 서버를 세워서 보내는 내용과 모든 실패를 확인한다 (PRD v2 BR-75, BR-78, BR-109). */
class ClaudeContentModeratorTest {

    FakeClaudeServer server;

    @BeforeEach
    void start() throws Exception {
        server = new FakeClaudeServer();
    }

    @AfterEach
    void stop() {
        server.close();
    }

    @Test
    void 글마다_걸린_항목을_보낸_순서대로_돌려준다() {
        server.answer("""
                {"results": [{"index": 1, "categories": ["INSULT", "HATE", "INSULT"]}, {"index": 0, "categories": []}]}
                """);

        assertThat(moderator().inspect(List.of("늦게 와서 아쉬웠어요", "나쁜 말"))).containsExactly(
                List.of(), List.of(ModerationCategory.INSULT, ModerationCategory.HATE));
        assertThat(server.lastBody()).contains("늦게 와서 아쉬웠어요", "나쁜 말", "claude-opus-5-6", "output_config");
        assertThat(server.lastApiKey()).isEqualTo("Bearer test-key");
        assertThat(server.calls()).isEqualTo(1);
    }

    @Test
    void 검사할_글이_없으면_부르지_않는다() {
        assertThat(moderator().inspect(List.of())).isEmpty();
        assertThat(server.calls()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"results\": []}",
            "{\"results\": [{\"index\": 0, \"categories\": []}]}",
            "{\"results\": [{\"index\": 0, \"categories\": []}, {\"index\": 0, \"categories\": []}]}",
            "{\"results\": [{\"index\": 0, \"categories\": []}, {\"index\": 2, \"categories\": []}]}",
            "{\"results\": [{\"index\": 0, \"categories\": []}, {\"index\": 1, \"categories\": [\"UNKNOWN\"]}]}",
            "{\"results\"",
            "걸리지 않아요"})
    void 답이_빠지거나_형식이_틀리면_통과시키지_않는다(String answer) {
        server.answer(answer);
        unavailable("하나", "둘");
    }

    @ParameterizedTest
    @ValueSource(strings = {"refusal", "max_tokens", "schema_enforcement_failed"})
    void 답을_끝내지_못하면_통과시키지_않는다(String stopReason) {
        server.answer("{\"results\": [{\"index\": 0, \"categories\": []}]}");
        server.stopReason(stopReason);
        unavailable("글");
    }

    @ParameterizedTest
    @ValueSource(ints = {400, 401, 429, 500, 529})
    void 오류_응답이면_다시_부르지_않고_실패한다(int status) {
        server.status(status);
        unavailable("글");
        assertThat(server.calls()).isEqualTo(1);
    }

    @Test
    void 늦으면_기다리지_않는다() {
        server.answer("{\"results\": [{\"index\": 0, \"categories\": []}]}");
        server.delay(Duration.ofSeconds(3));
        assertThatThrownBy(() -> new ClaudeContentModerator(client("test-key"), Duration.ofMillis(300))
                .inspect(List.of("글")))
                .extracting(e -> ((BusinessException) e).errorCode()).isEqualTo(ErrorCode.MODERATION_UNAVAILABLE);
    }

    @Test
    void 한꺼번에_부를_수_있는_수를_넘으면_기다리지_않고_실패하고_끝나면_다시_된다() throws Exception {
        server.answer("{\"results\": [{\"index\": 0, \"categories\": []}]}");
        server.delay(Duration.ofSeconds(1));
        ClaudeContentModerator moderator = moderator();
        CompletableFuture<?> first = CompletableFuture.supplyAsync(() -> moderator.inspect(List.of("먼저")));
        while (server.calls() == 0 && !first.isDone()) {
            Thread.sleep(5);
        }

        assertThatThrownBy(() -> moderator.inspect(List.of("나중")))
                .extracting(e -> ((BusinessException) e).errorCode()).isEqualTo(ErrorCode.MODERATION_UNAVAILABLE);
        first.get(20, TimeUnit.SECONDS);

        assertThat(server.calls()).isEqualTo(1);
        assertThat(moderator.inspect(List.of("다음"))).hasSize(1);
    }

    @Test
    void 키가_없으면_부르지_않고_실패한다() {
        assertThatThrownBy(() -> new ClaudeContentModerator(client(""), Duration.ofSeconds(5)).inspect(List.of("글")))
                .extracting(e -> ((BusinessException) e).errorCode()).isEqualTo(ErrorCode.MODERATION_UNAVAILABLE);
        assertThat(server.calls()).isZero();
    }

    private void unavailable(String... contents) {
        assertThatThrownBy(() -> moderator().inspect(List.of(contents)))
                .extracting(e -> ((BusinessException) e).errorCode()).isEqualTo(ErrorCode.MODERATION_UNAVAILABLE);
    }

    private ClaudeContentModerator moderator() {
        return new ClaudeContentModerator(client("test-key"), Duration.ofSeconds(10));
    }

    private ClaudeClient client(String key) {
        return new ClaudeClient(key, "claude-opus-5-6", server.url(), 1);
    }
}
