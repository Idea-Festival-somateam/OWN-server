package com.example.own.post.dto;

/** 일정 변경 응답. post는 PostDetail 전체이고, reopened는 이번 변경으로 모집 중으로 다시 열렸는지다. */
public record PostScheduleResponse(PostDetailResponse post, boolean reopened) {
}
