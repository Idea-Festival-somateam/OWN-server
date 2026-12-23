package com.example.own.video.domain;

import java.util.stream.IntStream;

/** 항목별 점수. 1~4점 정수다 (PRD v2 BR-98) */
public record VideoScores(int ready, int motion, int balance, int finish) {

    static final int ITEMS = 4;

    public VideoScores {
        if (IntStream.of(ready, motion, balance, finish).anyMatch(score -> score < 1 || score > 4)) {
            throw new IllegalArgumentException("점수는 1~4점이다");
        }
    }

    int sum() {
        return ready + motion + balance + finish;
    }
}
