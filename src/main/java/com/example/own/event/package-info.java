/**
 * Redis 이벤트 발행 (Spring → Nest, 채널 own:events). contracts/api/07-server-to-server.md, PRD 10.1·10.2
 *
 * <h2>사용법 (다른 도메인)</h2>
 * <pre>
 * &#64;Transactional
 * public void create(...) {
 *     // ... DB 작업 ...
 *     eventPublisher.publish(new EventPayload.PostCreated(post.getId(), authorId));
 * }
 * </pre>
 * <ul>
 *   <li>{@link com.example.own.event.EventPublisher#publish}를 DB 트랜잭션 안에서 부른다. 트랜잭션 밖에서 부르면 예외가 난다.</li>
 *   <li>이벤트는 트랜잭션이 커밋된 뒤에만 Redis로 나간다. 롤백되면 나가지 않는다.</li>
 *   <li>보낼 수 있는 종류와 payload는 {@link com.example.own.event.EventPayload}에 있다 (계약의 type 목록과 같다).</li>
 *   <li>eventId, version, occurredAt은 자동으로 채워진다. 직접 만들지 않는다.</li>
 *   <li>이벤트는 같은 트랜잭션에서 outbox_event 테이블에 저장된다 (Outbox). 발행에 실패하거나 받은 구독자가 0이면 {@link com.example.own.event.OutboxRelay}가 같은 eventId로 다시 발행한다. 기본 10초마다, 최대 30번 (own.event.outbox.*). 그래도 못 받으면 FAILED로 두고 로그를 남긴다.</li>
 *   <li>Redis 발행이 실패해도 이미 커밋된 업무는 되돌리지 않고 로그만 남긴다.</li>
 * </ul>
 */
package com.example.own.event;
