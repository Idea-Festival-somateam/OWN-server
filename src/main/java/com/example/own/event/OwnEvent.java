package com.example.own.event;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * own:events 채널로 나가는 공통 형식. 다시 발행해도 eventId는 그대로다 (Nest가 같은 eventId를 무시한다).
 */
public record OwnEvent(
        UUID eventId,
        String type,
        int version,
        OffsetDateTime occurredAt,
        EventPayload payload) {

    public static final int CURRENT_VERSION = 1;
}
