package com.example.own.event;

import java.nio.charset.StandardCharsets;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * 이벤트를 own:events 채널에 JSON으로 발행한다.
 */
@Component
public class RedisEventSender {

    public static final String CHANNEL = "own:events";

    private final StringRedisTemplate redis;
    private final JsonMapper jsonMapper;

    RedisEventSender(StringRedisTemplate redis, JsonMapper jsonMapper) {
        this.redis = redis;
        this.jsonMapper = jsonMapper;
    }

    /**
     * @return 메시지를 받은 구독자 수 (Outbox가 다시 발행할지 판단할 때 쓴다)
     */
    public long send(OwnEvent event) {
        byte[] message = jsonMapper.writeValueAsString(event).getBytes(StandardCharsets.UTF_8);
        Long receivers = redis.execute((RedisCallback<Long>) connection ->
                connection.publish(CHANNEL.getBytes(StandardCharsets.UTF_8), message));
        return receivers == null ? 0 : receivers;
    }
}
