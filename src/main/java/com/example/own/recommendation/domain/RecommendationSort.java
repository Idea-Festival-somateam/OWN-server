package com.example.own.recommendation.domain;

/** 조건 추천 정렬 (contracts/api/04-recommendation-ai.md의 sort). */
public enum RecommendationSort {
    /** 추천 점수가 높은 순 (기본). 같으면 일정이 가까운 순 */
    SCORE,
    /** 일정이 가까운 순 */
    START_SOON,
    /** 최신순 */
    LATEST
}
