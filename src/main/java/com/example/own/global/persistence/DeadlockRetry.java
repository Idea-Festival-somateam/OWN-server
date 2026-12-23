package com.example.own.global.persistence;

import java.util.function.Supplier;
import org.springframework.dao.CannotAcquireLockException;

/**
 * 교착으로 되돌려진 트랜잭션을 다시 한다. 같은 행을 동시에 넣고 지우면 MySQL이 교착을 풀려고 한쪽을 통째로 되돌리는데,
 * 되돌려진 쪽은 다시 하면 된다. 먼저 잠글 행이 없어서 잠금 순서로 막을 수 없는 저장·삭제에 쓴다.
 */
public final class DeadlockRetry {

    /** 처음 시도까지 합친 횟수 */
    static final int MAX_ATTEMPTS = 5;

    private DeadlockRetry() {
    }

    /**
     * @param transaction 트랜잭션 하나를 열고 끝내는 일. 바깥 트랜잭션 안에서 부르면 안 된다.
     *                    바깥까지 되돌려져서 다시 해도 소용이 없다
     */
    public static <T> T run(Supplier<T> transaction) {
        for (int attempt = 1; ; attempt++) {
            try {
                return transaction.get();
            } catch (CannotAcquireLockException e) {
                if (attempt == MAX_ATTEMPTS) {
                    throw e;
                }
            }
        }
    }
}
