package com.example.own.post.domain;

/** 서버 시간으로 다시 판단한 모집글 상태. 자동 마감·종료 작업이 늦어도 응답의 status가 맞게 나가게 한다 (FR-STATE-03). */
public record PostState(PostStatus status, ClosedReason closedReason) {
}
