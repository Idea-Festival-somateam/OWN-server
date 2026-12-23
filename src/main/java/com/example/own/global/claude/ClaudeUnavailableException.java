package com.example.own.global.claude;

/** Claude에게 쓸 수 있는 답을 받지 못했다. 까닭은 로그에 남겼고, 부르는 쪽이 자기 기능에 맞는 실패로 바꾼다. */
public class ClaudeUnavailableException extends RuntimeException {

    public ClaudeUnavailableException(String message) {
        super(message);
    }
}
