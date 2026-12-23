package com.example.own.global.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;

class DeadlockRetryTest {

    final AtomicInteger calls = new AtomicInteger();

    @Test
    void 교착이면_성공할_때까지_다시_한다() {
        String result = DeadlockRetry.run(() -> {
            if (calls.incrementAndGet() < DeadlockRetry.MAX_ATTEMPTS) {
                throw new CannotAcquireLockException("Deadlock found");
            }
            return "저장됨";
        });

        assertThat(result).isEqualTo("저장됨");
        assertThat(calls).hasValue(DeadlockRetry.MAX_ATTEMPTS);
    }

    @Test
    void 계속_교착이면_정한_횟수만_해_보고_그_오류를_던진다() {
        CannotAcquireLockException deadlock = new CannotAcquireLockException("Deadlock found");

        assertThatThrownBy(() -> DeadlockRetry.run(() -> {
            calls.incrementAndGet();
            throw deadlock;
        })).isSameAs(deadlock);

        assertThat(calls).hasValue(DeadlockRetry.MAX_ATTEMPTS);
    }

    @Test
    void 교착이_아닌_오류는_다시_하지_않는다() {
        assertThatThrownBy(() -> DeadlockRetry.run(() -> {
            calls.incrementAndGet();
            throw new DataIntegrityViolationException("uk_blocks");
        })).isInstanceOf(DataIntegrityViolationException.class);

        assertThat(calls).hasValue(1);
    }
}
