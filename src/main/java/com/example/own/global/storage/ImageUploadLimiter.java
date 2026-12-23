package com.example.own.global.storage;

import com.example.own.global.config.ClockConfig;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

/**
 * 사진 올리기 횟수 제한: 사용자당 하루 30번 (2026-12-21 결정). 넘으면 RATE_LIMITED.
 * 프로필, 모집글, 클럽 사진을 합쳐서 센다. 하루는 한국 시간 날짜이고 자정에 다시 센다.
 * 예전 사진을 지우지 않으므로 S3 용량이 끝없이 늘지 않게 막는다.
 */
@Component
public class ImageUploadLimiter {

    public static final int DAILY_LIMIT = 30;

    private static final String KEY = "image:uploads:";
    /** 날짜가 키에 들어가므로 하루만 지나면 필요 없다. 시계 차이를 생각해 이틀 뒤에 지운다. */
    private static final Duration KEY_TTL = Duration.ofDays(2);

    // KEYS: 그날 올린 수 / ARGV: 키를 지울 때까지의 초
    private static final RedisScript<Long> COUNT = RedisScript.of("""
            local count = redis.call('INCR', KEYS[1])
            if count == 1 then
                redis.call('EXPIRE', KEYS[1], ARGV[1])
            end
            return count
            """, Long.class);

    private final StringRedisTemplate redis;
    private final Clock clock;

    public ImageUploadLimiter(StringRedisTemplate redis, Clock clock) {
        this.redis = redis;
        this.clock = clock;
    }

    /** 사진 한 장을 세고, 오늘 30번 안이면 true */
    public boolean tryAcquire(long userId) {
        LocalDate today = LocalDate.ofInstant(clock.instant(), ClockConfig.SEOUL);
        String key = KEY + userId + ":" + today;
        return redis.execute(COUNT, List.of(key), String.valueOf(KEY_TTL.toSeconds())) <= DAILY_LIMIT;
    }
}
