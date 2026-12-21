package com.example.own.auth.repository;

import java.time.Duration;
import java.util.List;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Repository;

/**
 * 로그인 요청 속도 제한: 같은 IP에서 1분에 30번까지 (2026-12-19 결정).
 * 성공과 실패를 가리지 않고 요청 수만 센다. 계정을 잠그지 않으므로 PRD BR-14의 '로그인 실패 잠금 없음'과 맞는다.
 * 첫 요청부터 1분을 세고, 1분이 지나면 처음부터 다시 센다.
 */
@Repository
public class LoginRateLimiter {

    static final int MAX_REQUESTS = 30;
    static final Duration WINDOW = Duration.ofMinutes(1);

    private static final String KEY = "auth:login-requests:";

    // KEYS: 요청 수 / ARGV: 세는 시간
    private static final RedisScript<Long> COUNT = RedisScript.of("""
            local count = redis.call('INCR', KEYS[1])
            if count == 1 then
                redis.call('EXPIRE', KEYS[1], ARGV[1])
            end
            return count
            """, Long.class);

    private final StringRedisTemplate redis;

    public LoginRateLimiter(StringRedisTemplate redis) {
        this.redis = redis;
    }

    /** 요청 하나를 세고, 아직 제한 안이면 true */
    public boolean tryAcquire(String clientIp) {
        return redis.execute(COUNT, List.of(KEY + clientIp), String.valueOf(WINDOW.toSeconds())) <= MAX_REQUESTS;
    }
}
