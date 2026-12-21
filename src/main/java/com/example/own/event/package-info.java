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
 *   <li>Redis 발행이 실패해도 이미 커밋된 업무는 되돌리지 않고 로그만 남긴다. 유실 대비(Outbox)는 별도 작업이다.</li>
 * </ul>
 */
package com.example.own.event;
