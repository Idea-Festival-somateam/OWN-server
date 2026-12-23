package com.example.own.post.service;

/** 인원 부족 조건이 되어 작성자에게 알렸다 (PRD v2 BR-86). 글 하나에 한 번만 나온다. 자동 홍보(BR-93)가 커밋 뒤에 듣는다. */
public record PostShortageNotified(long postId) {
}
