package com.example.own.video.domain;

/** 분석 상태 (contracts/api/00-common.md) */
public enum VideoAnalysisStatus {
    /** 분석 중 */
    ANALYZING,
    /** 끝남 */
    DONE,
    /** 분석하지 못함 */
    FAILED
}
