package com.example.own.auth.repository;

import com.example.own.auth.domain.EmailCodePolicy;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Repository;

/**
 * 이메일 인증코드를 Redis에 저장한다. 확인과 변경을 Lua 스크립트 하나로 처리해서
 * 동시에 요청이 와도 재발송 제한과 틀린 횟수 제한을 넘지 않는다.
 *
 * <ul>
 * <li>auth:email-code:{이메일} - 코드, 만료 시각, 틀린 횟수</li>
 * <li>auth:email-code-sends:{이메일} - 최근 1시간 동안 보낸 시각</li>
 * <li>auth:email-verification:{인증 토큰} - 인증을 마친 이메일. 회원가입 때 확인한다</li>
 * </ul>
 *
 * 시각은 서버 Clock의 초 단위 값을 받아서 판단한다. Redis 만료 시간은 지난 값을 치우는 용도다.
 */
@Repository
public class EmailCodeStore {

    private static final String CODE_KEY = "auth:email-code:";
    private static final String SENDS_KEY = "auth:email-code-sends:";
    private static final String VERIFICATION_KEY = "auth:email-verification:";

    private static final String MISMATCH_PREFIX = "MISMATCH:";

    // KEYS: 코드, 발송 기록
    // ARGV: 코드, 지금, 코드 유효 시간, 재발송 간격, 발송 제한 기간, 발송 제한 횟수
    private static final RedisScript<String> ISSUE = RedisScript.of("""
            local now = tonumber(ARGV[2])
            redis.call('ZREMRANGEBYSCORE', KEYS[2], '-inf', now - tonumber(ARGV[5]))
            local last = redis.call('ZREVRANGE', KEYS[2], 0, 0, 'WITHSCORES')
            if last[2] and now < tonumber(last[2]) + tonumber(ARGV[4]) then
                return 'TOO_SOON'
            end
            if redis.call('ZCARD', KEYS[2]) >= tonumber(ARGV[6]) then
                return 'RATE_LIMITED'
            end
            redis.call('ZADD', KEYS[2], now, ARGV[2])
            redis.call('EXPIRE', KEYS[2], ARGV[5])
            redis.call('HSET', KEYS[1], 'code', ARGV[1], 'expiresAt', now + tonumber(ARGV[3]), 'attempts', 0)
            redis.call('EXPIRE', KEYS[1], ARGV[3])
            return 'ISSUED'
            """, String.class);

    // KEYS: 코드, 발송 기록 / ARGV: 코드, 보낸 시각
    private static final RedisScript<Long> CANCEL = RedisScript.of("""
            if redis.call('HGET', KEYS[1], 'code') == ARGV[1] then
                redis.call('DEL', KEYS[1])
            end
            return redis.call('ZREM', KEYS[2], ARGV[2])
            """, Long.class);

    // KEYS: 코드, 인증 토큰
    // ARGV: 입력한 코드, 지금, 최대 틀린 횟수, 이메일, 인증 유효 시간
    private static final RedisScript<String> VERIFY = RedisScript.of("""
            local saved = redis.call('HMGET', KEYS[1], 'code', 'expiresAt', 'attempts')
            if not saved[1] or tonumber(ARGV[2]) >= tonumber(saved[2]) then
                return 'EXPIRED'
            end
            local max = tonumber(ARGV[3])
            if tonumber(saved[3]) >= max then
                return 'ATTEMPTS_EXCEEDED'
            end
            if saved[1] == ARGV[1] then
                redis.call('DEL', KEYS[1])
                redis.call('SET', KEYS[2], ARGV[4], 'EX', ARGV[5])
                return 'VERIFIED'
            end
            local attempts = redis.call('HINCRBY', KEYS[1], 'attempts', 1)
            if attempts >= max then
                return 'ATTEMPTS_EXCEEDED'
            end
            return 'MISMATCH:' .. (max - attempts)
            """, String.class);

    private final StringRedisTemplate redis;

    public EmailCodeStore(StringRedisTemplate redis) {
        this.redis = redis;
    }

    /** 재발송 간격과 발송 횟수를 확인하고 새 코드를 저장한다. 저장하면 이전 코드는 쓸 수 없다. */
    public IssueResult issue(String email, String code, Instant now) {
        String result = redis.execute(ISSUE, List.of(CODE_KEY + email, SENDS_KEY + email),
                code,
                epochSecond(now),
                seconds(EmailCodePolicy.CODE_TTL),
                seconds(EmailCodePolicy.RESEND_INTERVAL),
                seconds(EmailCodePolicy.SEND_WINDOW),
                String.valueOf(EmailCodePolicy.MAX_SENDS_PER_WINDOW));
        return IssueResult.valueOf(result);
    }

    /** 메일을 보내지 못했을 때 되돌린다. 사용자가 1분을 기다리지 않고 다시 요청할 수 있다. */
    public void cancelIssue(String email, String code, Instant issuedAt) {
        redis.execute(CANCEL, List.of(CODE_KEY + email, SENDS_KEY + email), code, epochSecond(issuedAt));
    }

    /** 코드를 확인한다. 맞으면 코드를 지우고 인증 토큰을 저장한다. 틀리면 틀린 횟수를 올린다. */
    public VerifyResult verify(String email, String code, String verificationToken, Instant now) {
        String result = redis.execute(VERIFY, List.of(CODE_KEY + email, VERIFICATION_KEY + verificationToken),
                code,
                epochSecond(now),
                String.valueOf(EmailCodePolicy.MAX_ATTEMPTS),
                email,
                seconds(EmailCodePolicy.VERIFICATION_TTL));
        if (result.startsWith(MISMATCH_PREFIX)) {
            int remaining = Integer.parseInt(result.substring(MISMATCH_PREFIX.length()));
            return new VerifyResult(VerifyStatus.MISMATCH, remaining);
        }
        return new VerifyResult(VerifyStatus.valueOf(result), 0);
    }

    /** 인증을 마친 이메일. 토큰이 틀렸거나 30분이 지났으면 비어 있다. */
    public Optional<String> findVerifiedEmail(String verificationToken) {
        return Optional.ofNullable(redis.opsForValue().get(VERIFICATION_KEY + verificationToken));
    }

    public void deleteVerification(String verificationToken) {
        redis.delete(VERIFICATION_KEY + verificationToken);
    }

    private static String epochSecond(Instant instant) {
        return String.valueOf(instant.getEpochSecond());
    }

    private static String seconds(Duration duration) {
        return String.valueOf(duration.toSeconds());
    }

    public enum IssueResult {
        ISSUED, TOO_SOON, RATE_LIMITED
    }

    public enum VerifyStatus {
        VERIFIED, MISMATCH, EXPIRED, ATTEMPTS_EXCEEDED
    }

    /** @param remainingAttempts MISMATCH일 때만 쓴다 */
    public record VerifyResult(VerifyStatus status, int remainingAttempts) {
    }
}
