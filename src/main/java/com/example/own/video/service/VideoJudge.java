package com.example.own.video.service;

import com.example.own.video.domain.VideoFailureReason;
import com.example.own.video.domain.VideoJudgement;
import com.example.own.video.domain.VideoMotion;

/** 사진을 보고 점수를 매긴다. 테스트에서는 가짜로 바꾼다. */
interface VideoJudge {

    /** @throws CannotJudgeException 점수를 매길 수 없음 */
    VideoJudgement judge(VideoMotion motion, VideoFrames frames);

    class CannotJudgeException extends RuntimeException {

        private final transient VideoFailureReason reason;

        CannotJudgeException(VideoFailureReason reason) {
            super("영상을 분석할 수 없다: " + reason);
            this.reason = reason;
        }

        VideoFailureReason reason() {
            return reason;
        }
    }
}
