package com.example.own.video.domain;

/** 분석하지 못한 이유 (PRD v2 BR-100) */
public enum VideoFailureReason {
    /** 사람이 안 보임 */
    NO_PERSON,
    /** 운동 영상이 아님 */
    NOT_EXERCISE,
    /** 너무 어두움 */
    TOO_DARK,
    /** AI 장애, 시간 초과, 형식이 틀린 응답, 서버가 다시 시작됨 */
    AI_ERROR
}
