package com.example.own.event;

import java.nio.charset.StandardCharsets;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * 이벤트 JSON을 own:events 채널에 발행한다.
 */
@Component
public class RedisEventSender {

    public static final String CHANNEL = "own:events";

    private final StringRedisTemplate redis;

    RedisEventSender(StringRedisTemplate redis) {
        this.redis = redis;
    }

    /**
     * @return 메시지를 받은 구독자 수. 0이면 아무도 못 받은 것이라 Outbox가 다시 발행한다.
     */
    public long send(String message) {
        byte[] body = message.getBytes(StandardCharsets.UTF_8);
        Long receivers = redis.execute((RedisCallback<Long>) connection ->
                connection.publish(CHANNEL.getBytes(StandardCharsets.UTF_8), body));
        return receivers == null ? 0 : receivers;
    }
}
