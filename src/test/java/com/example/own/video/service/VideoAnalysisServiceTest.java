package com.example.own.video.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.own.user.domain.Sport;
import com.example.own.video.domain.VideoAnalysis;
import com.example.own.video.domain.VideoAnalysisStatus;
import com.example.own.video.domain.VideoConfidence;
import com.example.own.video.domain.VideoFailureReason;
import com.example.own.video.domain.VideoJudgement;
import com.example.own.video.domain.VideoMotion;
import com.example.own.video.domain.VideoScores;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.multipart.MultipartFile;

/** 어떻게 끝나든 사진을 바로 지우고 분석을 끝내는지 본다 (PRD v2 BR-100, BR-101). */
class VideoAnalysisServiceTest {

    static final VideoJudgement JUDGEMENT = new VideoJudgement(new VideoScores(3, 3, 2, 3), VideoConfidence.HIGH,
            List.of(), List.of());

    final VideoAnalysisRecords records = mock(VideoAnalysisRecords.class);
    final List<byte[]> seen = new ArrayList<>();
    final List<Runnable> queued = new ArrayList<>();

    @BeforeEach
    void setUp() {
        VideoAnalysis analysis = new VideoAnalysis(1, VideoMotion.TENNIS_SERVE, Instant.EPOCH);
        ReflectionTestUtils.setField(analysis, "id", 700L);
        when(records.start(1, VideoMotion.TENNIS_SERVE)).thenReturn(analysis);
    }

    @Test
    void 바로_돌아온_뒤에_분석하고_사진을_지운다() {
        VideoJudge judge = remember(() -> JUDGEMENT);

        var started = start(judge);

        assertThat(started.status()).isEqualTo(VideoAnalysisStatus.ANALYZING);
        assertThat(seen).isEmpty();
        queued.forEach(Runnable::run);
        verify(records).finish(700, JUDGEMENT);
        wiped();
    }

    @Test
    void 분석하지_못해도_사진을_지우고_이유를_남긴다() {
        start(remember(() -> {
            throw new VideoJudge.CannotJudgeException(VideoFailureReason.TOO_DARK);
        }));
        queued.forEach(Runnable::run);

        verify(records).fail(700, VideoFailureReason.TOO_DARK);
        wiped();
    }

    @Test
    void 예상하지_못한_오류여도_사진을_지우고_AI_ERROR로_끝낸다() {
        start(remember(() -> {
            throw new IllegalStateException("오류");
        }));
        queued.forEach(Runnable::run);

        verify(records).fail(700, VideoFailureReason.AI_ERROR);
        wiped();
    }

    @Test
    void 결과를_저장하기_전에_사진을_먼저_지운다() {
        doThrow(new IllegalStateException("DB 오류")).when(records).finish(anyLong(), any());
        start(remember(() -> JUDGEMENT));

        queued.forEach(Runnable::run);

        verify(records).fail(700, VideoFailureReason.AI_ERROR);
        wiped();
    }

    @Test
    void 밀려서_받을_수_없으면_AI를_부르지_않고_실패로_끝낸다() {
        VideoJudge judge = mock(VideoJudge.class);
        VideoAnalysisService service = new VideoAnalysisService(records, judge, task -> {
            throw new TaskRejectedException("가득 참");
        }, 1, 1);

        var started = service.start(1, Sport.TENNIS, VideoMotion.TENNIS_SERVE, true, FrameFiles.files(4));

        assertThat(started.analysisId()).isEqualTo(700);
        verify(records).fail(700, VideoFailureReason.AI_ERROR);
        verify(judge, never()).judge(any(), any());
    }

    @Test
    void 자리가_없으면_사진을_옮기지_않고_실패로_끝내고_끝난_자리는_다시_쓴다() throws Exception {
        VideoAnalysisService service = new VideoAnalysisService(records, remember(() -> JUDGEMENT), queued::add, 1, 0);
        service.start(1, Sport.TENNIS, VideoMotion.TENNIS_SERVE, true, FrameFiles.files(4));
        MultipartFile untouched = mock(MultipartFile.class);

        service.start(1, Sport.TENNIS, VideoMotion.TENNIS_SERVE, true, Collections.nCopies(4, untouched));

        verify(untouched, never()).getBytes();
        verify(records).fail(700, VideoFailureReason.AI_ERROR);
        assertThat(queued).hasSize(1);
        queued.get(0).run();
        service.start(1, Sport.TENNIS, VideoMotion.TENNIS_SERVE, true, FrameFiles.files(4));
        assertThat(queued).hasSize(2);
    }

    @Test
    void 저장하지_못하면_분석을_시작하지_않는다() {
        when(records.start(1, VideoMotion.TENNIS_SERVE)).thenThrow(new IllegalStateException("DB 오류"));

        assertThatThrownBy(() -> start(mock(VideoJudge.class))).isInstanceOf(IllegalStateException.class);
        assertThat(queued).isEmpty();
    }

    private com.example.own.video.dto.VideoAnalysisStartedResponse start(VideoJudge judge) {
        return new VideoAnalysisService(records, judge, queued::add, 1, 1)
                .start(1, Sport.TENNIS, VideoMotion.TENNIS_SERVE, true, FrameFiles.files(4));
    }

    /** 받은 사진의 배열을 기억해 두고, 볼 때는 아직 내용이 있는지 확인한다 */
    private VideoJudge remember(java.util.function.Supplier<VideoJudgement> result) {
        return (motion, frames) -> {
            frames.images().forEach(image -> seen.add(image.content()));
            assertThat(seen).hasSize(4).allSatisfy(content -> assertThat(content[0]).isNotZero());
            return result.get();
        };
    }

    private void wiped() {
        assertThat(seen).hasSize(4).allSatisfy(content -> assertThat(content).containsOnly(0));
    }
}
