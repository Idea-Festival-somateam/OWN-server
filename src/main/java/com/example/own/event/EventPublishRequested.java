package com.example.own.event;

/**
 * 트랜잭션 커밋 뒤에 Redis로 보낼 이벤트의 eventId. 도메인 코드는 이것을 직접 쓰지 않고 {@link EventPublisher}를 쓴다.
 */
record EventPublishRequested(String eventId) {
}
