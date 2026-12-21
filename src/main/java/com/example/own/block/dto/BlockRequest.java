package com.example.own.block.dto;

import jakarta.validation.constraints.NotNull;

/** 차단하기 요청 (contracts/api/05-mypage-notification.md의 POST /v1/blocks). */
public record BlockRequest(@NotNull Long userId) {
}
