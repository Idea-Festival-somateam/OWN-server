package com.example.own.grade.domain;

/** 한 경기에서 받은 수준 비교의 결과 (PRD v2 BR-104) */
public enum GameOutcome {
    HIGHER, SAME, LOWER;

    /** 가장 많이 받은 평가. 동수면 맞음이다. */
    public static GameOutcome of(long higher, long same, long lower) {
        if (higher > same && higher > lower) {
            return HIGHER;
        }
        if (lower > same && lower > higher) {
            return LOWER;
        }
        return SAME;
    }
}
