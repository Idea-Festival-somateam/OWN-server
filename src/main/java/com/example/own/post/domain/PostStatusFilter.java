package com.example.own.post.domain;

/** 목록의 status 쿼리. PostStatus 값이거나 ALL(모집 중·모집 완료·종료 전부, 모집 취소는 뺀다). 기본은 OPEN. */
public enum PostStatusFilter {
    OPEN, CLOSED, CANCELLED, ENDED, ALL
}
