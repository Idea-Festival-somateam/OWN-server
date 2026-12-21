package com.example.own.auth.repository;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Repository;

/**
 * 발급한 Refresh 토큰을 Redis에 기록하고 한 번만 쓰게 한다 (docs/contracts/jwt.md '서버가 기억하는 것', '재발급').
 * 토큰 문자열이 아니라 jti만 남긴다.
 *
 * <ul>
 * <li>auth:refresh-token:{jti} - 사용자, 묶음, 쓴 시각(usedAt). 쓴 뒤에도 토큰이 만료될 때까지 남긴다</li>
 * <li>auth:refresh-family:{묶음} - 살아 있는 묶음과 그 사용자. 지우면 그 묶음의 토큰을 모두 쓸 수 없다</li>
 * <li>auth:refresh-families:{사용자} - 그 사용자의 묶음 목록. 모두 폐기할 때 쓴다</li>
 * </ul>
 *
 * 스크립트 안에서 묶음 키를 만들어 지우므로 Redis Cluster에서는 쓸 수 없다 (지금은 Redis 1대).
 */
@Repository
public class RefreshTokenStore {

    /** 쓴 지 이 시간 안에 다시 온 토큰은 응답을 못 받고 다시 보낸 요청으로 본다 */
    static final Duration RETRY_WINDOW = Duration.ofSeconds(10);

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

    // KEYS: 쓰려는 토큰, 묶음, 사용자의 묶음 목록, 새 토큰
    // ARGV: 사용자, 묶음, 지금(밀리초), 다시 보낸 요청으로 보는 시간(밀리초), 새 만료 시각, 새 토큰의 남은 시간, 묶음 키 앞부분
    private static final RedisScript<String> ROTATE = RedisScript.of("""
            if redis.call('EXISTS', KEYS[1]) == 0 or redis.call('EXISTS', KEYS[2]) == 0 then
                return 'NOT_FOUND'
            end
            local usedAt = redis.call('HGET', KEYS[1], 'usedAt')
            if usedAt then
                if tonumber(ARGV[3]) - tonumber(usedAt) <= tonumber(ARGV[4]) then
                    redis.call('DEL', KEYS[2])
                    redis.call('ZREM', KEYS[3], ARGV[2])
                    return 'RETRIED'
                end
                for _, family in ipairs(redis.call('ZRANGE', KEYS[3], 0, -1)) do
                    redis.call('DEL', ARGV[7] .. family)
                end
                redis.call('DEL', KEYS[2], KEYS[3])
                return 'REUSED'
            end
            redis.call('HSET', KEYS[1], 'usedAt', ARGV[3])
            redis.call('HSET', KEYS[4], 'userId', ARGV[1], 'family', ARGV[2])
            redis.call('EXPIRE', KEYS[4], ARGV[6])
            redis.call('SET', KEYS[2], ARGV[1], 'EX', ARGV[6])
            redis.call('ZADD', KEYS[3], ARGV[5], ARGV[2])
            redis.call('EXPIRE', KEYS[3], ARGV[6])
            return 'ROTATED'
            """, String.class);

    // KEYS: 묶음, 사용자의 묶음 목록 / ARGV: 묶음
    private static final RedisScript<Long> REVOKE_FAMILY = RedisScript.of("""
            redis.call('ZREM', KEYS[2], ARGV[1])
            return redis.call('DEL', KEYS[1])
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
                secondsBetween(now, expiresAt));
    }

    /**
     * 토큰을 '사용함'으로 바꾸고 같은 묶음의 새 토큰을 기록한다. 한 번에 처리하므로 동시에 와도 하나만 ROTATED다.
     * 이미 쓴 토큰이면 결과에 맞게 묶음을 폐기한다.
     */
    public RotateResult rotate(long userId, String familyId, String jti, String newJti, Instant now,
                               Instant newExpiresAt) {
        return RotateResult.valueOf(redis.execute(ROTATE,
                List.of(TOKEN_KEY + jti, FAMILY_KEY + familyId, USER_FAMILIES_KEY + userId, TOKEN_KEY + newJti),
                String.valueOf(userId),
                familyId,
                String.valueOf(now.toEpochMilli()),
                String.valueOf(RETRY_WINDOW.toMillis()),
                String.valueOf(newExpiresAt.getEpochSecond()),
                secondsBetween(now, newExpiresAt),
                FAMILY_KEY));
    }

    /** 묶음 하나(기기 하나의 로그인)를 폐기한다. 이미 폐기됐으면 아무 일도 하지 않는다. */
    public void revokeFamily(long userId, String familyId) {
        redis.execute(REVOKE_FAMILY, List.of(FAMILY_KEY + familyId, USER_FAMILIES_KEY + userId), familyId);
    }

    private static String secondsBetween(Instant now, Instant expiresAt) {
        return String.valueOf(Duration.between(now, expiresAt).toSeconds());
    }

    public enum RotateResult {
        /** 새 토큰으로 바꿨다 */
        ROTATED,
        /** 기록에 없다 (로그아웃했거나 이미 폐기됨) */
        NOT_FOUND,
        /** 쓴 지 10초 안에 다시 왔다. 그 묶음만 폐기했다 */
        RETRIED,
        /** 쓴 지 10초가 넘어 다시 왔다. 그 사용자의 묶음을 모두 폐기했다 */
        REUSED
    }
}
