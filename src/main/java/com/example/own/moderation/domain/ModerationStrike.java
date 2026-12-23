package com.example.own.moderation.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * 걸린 횟수가 한 번 오른 기록 (PRD v2 BR-79~BR-81). 사용자의 지금 횟수와 타임아웃은 마지막 줄만 보면 안다.
 * 횟수가 늘수록 타임아웃이 길어지므로 새 타임아웃은 늘 앞의 것보다 늦게 끝난다.
 * 줄을 더할 때는 사용자 행을 먼저 잠근다. 그래서 동시에 걸려도 횟수가 겹치지 않는다.
 */
@Entity
@Table(name = "moderation_strikes",
        indexes = @Index(name = "idx_moderation_strikes_user", columnList = "user_id"))
public class ModerationStrike {

    /** 걸리지 않고 이만큼 지나면 횟수가 0이 된다 (BR-81) */
    public static final Duration RESET_AFTER = Duration.ofDays(30);

    /** 계약의 timeoutId로도 쓴다 */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    /** 이번까지 걸린 횟수 */
    @Column(name = "strike_count", nullable = false, updatable = false)
    private int strikeCount;

    @Column(name = "flagged_at", nullable = false, updatable = false)
    private Instant flaggedAt;

    /** 타임아웃이 끝나는 시각. 경고면 null */
    @Column(name = "timeout_until", updatable = false)
    private Instant timeoutUntil;

    protected ModerationStrike() {
    }

    /** @param previous 이 사용자의 마지막 기록. 없으면 null */
    public static ModerationStrike next(long userId, ModerationStrike previous, Instant now) {
        ModerationStrike strike = new ModerationStrike();
        strike.userId = userId;
        strike.strikeCount = (previous == null ? 0 : previous.countAt(now)) + 1;
        // DB에 남는 자리까지만 써서, 처음 응답과 다시 읽은 응답의 시각이 같다
        strike.flaggedAt = now.truncatedTo(ChronoUnit.MICROS);
        Duration timeout = timeoutFor(strike.strikeCount);
        strike.timeoutUntil = timeout == null ? null : strike.flaggedAt.plus(timeout);
        return strike;
    }

    /** @return 1번째는 경고라 null */
    private static Duration timeoutFor(int count) {
        return switch (count) {
            case 1 -> null;
            case 2 -> Duration.ofHours(24);
            case 3 -> Duration.ofDays(7);
            default -> Duration.ofDays(30);
        };
    }

    /** 이 기록 뒤로 걸리지 않았을 때 now의 횟수 */
    public int countAt(Instant now) {
        return now.isBefore(resetAt()) ? strikeCount : 0;
    }

    /** 타임아웃을 받았으면 끝난 때부터, 경고면 받은 때부터 센다 (BR-81) */
    public Instant resetAt() {
        return (timeoutUntil == null ? flaggedAt : timeoutUntil).plus(RESET_AFTER);
    }

    public boolean isTimeoutActive(Instant now) {
        return timeoutUntil != null && now.isBefore(timeoutUntil);
    }

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public int getStrikeCount() {
        return strikeCount;
    }

    public Instant getFlaggedAt() {
        return flaggedAt;
    }

    public Instant getTimeoutUntil() {
        return timeoutUntil;
    }
}
