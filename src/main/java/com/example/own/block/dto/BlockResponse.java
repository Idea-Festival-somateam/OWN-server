package com.example.own.block.dto;

import com.example.own.block.domain.Block;
import com.example.own.global.config.ClockConfig;
import java.time.OffsetDateTime;

/** 차단한 상대 (POST /v1/blocks 응답, GET /v1/blocks의 content 항목). */
public record BlockResponse(long userId, String nickname, String profileImageUrl, OffsetDateTime blockedAt) {

    /** block.getBlocked()를 읽으니 영속성 컨텍스트 안이거나 blocked를 함께 불러온 뒤에 부른다. */
    public static BlockResponse from(Block block) {
        return new BlockResponse(block.getBlocked().getId(), block.getBlocked().getNickname(),
                block.getBlocked().getProfileImageUrl(), ClockConfig.toSeoul(block.getBlockedAt()));
    }
}
