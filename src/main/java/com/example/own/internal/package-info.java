/**
 * Nest 채팅 서버만 부르는 내부 API (/internal/v1/..., X-Internal-Token). contracts/api/07-server-to-server.md
 *
 * <ul>
 *   <li>인증: {@link com.example.own.internal.security.InternalSecurityConfig}가 /internal/**만 맡는 체인을 앱용 체인보다
 *       먼저 둔다. X-Internal-Token이 환경 변수 INTERNAL_API_TOKEN과 같아야 하고, 없거나 다르면 401 UNAUTHORIZED.
 *       사용자 Access 토큰은 보지 않는다. 토큰 값은 로그에 남기지 않는다.</li>
 *   <li>내부 API의 userId 쿼리·본문은 Nest가 보낸 값이라 써도 된다. 응답은 항상 DB의 최신 상태로 만든다.</li>
 *   <li>POST /internal/v1/users/summaries: 요청 순서대로, 같은 ID는 한 번, 없는 사용자는 뺀다. 한 번에 최대 100명.
 *       withdrawn은 탈퇴가 MVP 이후라 항상 false. 최대 100명과 없는 사용자 빼기는 계약에 없는 제안이라 확인이 필요하다.</li>
 *   <li>GET /internal/v1/posts/{postId}/chat-membership?userId=: 작성자면 AUTHOR, 확정 참가자면 PARTICIPANT, 그 밖(취소한 사람,
 *       없는 회원)은 NONE. readOnly는 서버 시간 기준 종료, closed는 모집 취소. 없거나 삭제된 글은 404 POST_NOT_FOUND (BR-21).</li>
 *   <li>GET /internal/v1/posts/{postId}/summary: postId, authorId, title, startAt(+09:00), 서버 시간 기준 status.
 *       없거나 삭제된 글은 404 POST_NOT_FOUND.</li>
 * </ul>
 */
package com.example.own.internal;
