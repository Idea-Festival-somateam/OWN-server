package com.example.own.video.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.own.global.claude.ClaudeClient;
import com.example.own.support.FakeClaudeServer;
import com.example.own.video.domain.VideoConfidence;
import com.example.own.video.domain.VideoFailureReason;
import com.example.own.video.domain.VideoJudgement;
import com.example.own.video.domain.VideoMotion;
import com.example.own.video.domain.VideoScores;
import java.time.Duration;
import java.util.Base64;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/** 진짜 Claude 대신 가짜 HTTP 서버를 세워서 보내는 내용과 실패를 확인한다 (PRD v2 BR-98~100, BR-109). */
class ClaudeVideoJudgeTest {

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
    void 사진과_종목과_동작의_기준표를_요청에_바로_넣어_보낸다() {
        server.answer(answer("NONE", 3, "[\"몸보다 앞에서 치고 있어요.\"]"));
        VideoFrames frames = FrameFiles.frames(4);

        VideoJudgement judgement = judge(frames);

        assertThat(judgement).isEqualTo(new VideoJudgement(new VideoScores(3, 3, 2, 3), VideoConfidence.MEDIUM,
                java.util.List.of("몸보다 앞에서 치고 있어요."), java.util.List.of()));
        assertThat(server.lastBody()).contains("종목: 배드민턴", "동작: 스매시", "반대 손으로 셔틀콕을 가리켜",
                "image/jpeg", "image/png", "base64",
                Base64.getEncoder().encodeToString(frames.images().get(0).content()))
                .doesNotContain("file_id", "\"url\"");
    }

    @ParameterizedTest
    @EnumSource(value = VideoFailureReason.class, names = "AI_ERROR", mode = EnumSource.Mode.EXCLUDE)
    void 볼_수_없는_영상이면_점수를_쓰지_않고_이유를_준다(VideoFailureReason reason) {
        server.answer(answer(reason.name(), 1, "[]"));

        failed(reason);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 5})
    void 점수가_1점에서_4점_밖이면_AI_ERROR다(int score) {
        server.answer(answer("NONE", score, "[]"));

        failed(VideoFailureReason.AI_ERROR);
    }

    @Test
    void 장애나_형식이_틀린_답이나_시간_초과는_AI_ERROR다() {
        server.answer("점수를 매길 수 없어요");
        failed(VideoFailureReason.AI_ERROR);
        server.status(529);
        failed(VideoFailureReason.AI_ERROR);
        server.status(200);
        server.delay(Duration.ofSeconds(3));
        assertThatThrownBy(() -> judge(FrameFiles.frames(4), Duration.ofMillis(300)))
                .isInstanceOfSatisfying(VideoJudge.CannotJudgeException.class,
                        e -> assertThat(e.reason()).isEqualTo(VideoFailureReason.AI_ERROR));
    }

    @Test
    void 글은_세_개까지만_쓰고_비었거나_너무_긴_것은_버린다() {
        server.answer(answer("NONE", 3, "[\" \", \"" + "가".repeat(400) + "\", \"하나\", \"둘\", \"셋\", \"넷\"]"));

        assertThat(judge(FrameFiles.frames(4)).strengths()).containsExactly("하나", "둘", "셋");
    }

    private static String answer(String problem, int ready, String strengths) {
        return """
                {"problem": "%s", "ready": %d, "motion": 3, "balance": 2, "finish": 3, "confidence": "MEDIUM",
                 "strengths": %s, "improvements": []}
                """.formatted(problem, ready, strengths);
    }

    private void failed(VideoFailureReason reason) {
        assertThatThrownBy(() -> judge(FrameFiles.frames(4)))
                .isInstanceOfSatisfying(VideoJudge.CannotJudgeException.class,
                        e -> assertThat(e.reason()).isEqualTo(reason));
    }

    private VideoJudgement judge(VideoFrames frames) {
        return judge(frames, Duration.ofSeconds(10));
    }

    private VideoJudgement judge(VideoFrames frames, Duration timeout) {
        return new ClaudeVideoJudge(new ClaudeClient("test-key", "claude-opus-5-6", server.url(), 1), timeout)
                .judge(VideoMotion.BADMINTON_SMASH, frames);
    }
}
