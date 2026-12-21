package com.example.own.post.domain;

/** 모집글 목록 정렬 (contracts/api/03-posts.md GET /v1/posts의 sort). */
public enum PostSort {
    /** 최신순 (기본) */
    LATEST,
    /** 일정순: 시작 시간이 빠른 순 */
    START_SOON,
    /** 남은 자리가 많은 순 */
    REMAINING,
    /** 마감 임박순: 마감 시간이 가까운 순 */
    DEADLINE_SOON
}
