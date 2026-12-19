package com.example.own.auth.repository;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Repository;

/**
 * 발급한 Refresh 토큰을 Redis에 기록한다 (docs/contracts/jwt.md '서버가 기억하는 것'). 토큰 문자열이 아니라 jti만 남긴다.
 *
 * <ul>
 * <li>auth:refresh-token:{jti} - 사용자, 묶음. 사용 여부도 여기에 남긴다 (재발급)</li>
 * <li>auth:refresh-family:{묶음} - 살아 있는 묶음과 그 사용자. 지우면 그 묶음의 토큰을 모두 쓸 수 없다</li>
 * <li>auth:refresh-families:{사용자} - 그 사용자의 묶음 목록. 모두 폐기할 때 쓴다</li>
 * </ul>
 */
@Repository
public class RefreshTokenStore {

    private static final String TOKEN_KEY = "auth:refresh-token:";
    private static final String FAMILY_KEY = "auth:refresh-family:";
    private static final String USER_FAMILIES_KEY = "auth:refresh-families:";

    // KEYS: 토큰, 묶음, 사용자의 묶음 목록
    // ARGV: 사용자, 묶음, 지금, 만료 시각, 남은 시간
    private static final RedisScript<Long> SAVE = RedisScript.of("""
            redis.call('HSET', KEYS[1], 'userId', ARGV[1], 'family', ARGV[2])
            redis.call('EXPIRE', KEYS[1], ARGV[5])
            redis.call('SET', KEYS[2], ARGV[1], 'EX', ARGV[5])
            redis.call('ZREMRANGEBYSCORE', KEYS[3], '-inf', ARGV[3])
            redis.call('ZADD', KEYS[3], ARGV[4], ARGV[2])
            redis.call('EXPIRE', KEYS[3], ARGV[5])
            return 1
            """, Long.class);

    private final StringRedisTemplate redis;

    public RefreshTokenStore(StringRedisTemplate redis) {
        this.redis = redis;
    }

    /** 새로 로그인해서 만든 토큰을 기록한다. 모든 기록은 토큰이 만료될 때 지워진다. */
    public void saveNewFamily(long userId, String jti, String familyId, Instant now, Instant expiresAt) {
        redis.execute(SAVE,
                List.of(TOKEN_KEY + jti, FAMILY_KEY + familyId, USER_FAMILIES_KEY + userId),
                String.valueOf(userId),
                familyId,
                String.valueOf(now.getEpochSecond()),
                String.valueOf(expiresAt.getEpochSecond()),
                String.valueOf(Duration.between(now, expiresAt).toSeconds()));
    }
}
