package com.example.own.moderation.domain;

/** 걸린 글을 쓴 곳 (contracts/api/00-common.md) */
public enum FlaggedSource {
    /** 참가자 댓글 */
    COMMENT,
    /** 단체 채팅 (모임, 클럽, 연합) */
    GROUP_CHAT
}
