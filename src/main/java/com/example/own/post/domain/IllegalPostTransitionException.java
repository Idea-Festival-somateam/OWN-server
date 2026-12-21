package com.example.own.post.domain;

/** PRD 6.3이 허용하지 않는 상태 전이를 시도했다. 호출한 코드의 실수라서 사용자 에러가 아니라 서버 오류로 다룬다. */
public class IllegalPostTransitionException extends IllegalStateException {

    public IllegalPostTransitionException(String message) {
        super(message);
    }
}
