package com.example.own.video.dto;

import com.example.own.user.domain.Sport;
import com.example.own.video.domain.VideoMotion;
import com.example.own.video.service.VideoFrames;
import java.util.Arrays;
import java.util.List;

/** GET /v1/ai/video-motions 응답 */
public record VideoMotionsResponse(int maxDurationSeconds, Frame frame, List<SportMotions> sports) {

    /** 영상 길이. 앱이 지킨다. 서버는 영상을 받지 않아서 확인할 수 없다 (PRD v2 BR-96) */
    private static final int MAX_DURATION_SECONDS = 15;

    public record Frame(int minCount, int maxCount, int maxLongSide, long maxBytes) {
    }

    public record SportMotions(Sport sport, List<Motion> motions) {
    }

    public record Motion(VideoMotion code, String name, String angle) {
    }

    /** 기타 종목은 동작이 없어서 빠진다 (BR-95) */
    public static VideoMotionsResponse create() {
        return new VideoMotionsResponse(MAX_DURATION_SECONDS,
                new Frame(VideoFrames.MIN_COUNT, VideoFrames.MAX_COUNT, VideoFrames.MAX_LONG_SIDE,
                        VideoFrames.MAX_SIZE.toBytes()),
                Arrays.stream(VideoMotion.values()).map(VideoMotion::sport).distinct()
                        .map(sport -> new SportMotions(sport, VideoMotion.of(sport).stream()
                                .map(motion -> new Motion(motion, motion.displayName(), motion.angle()))
                                .toList()))
                        .toList());
    }
}
