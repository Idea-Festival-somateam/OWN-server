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
 *   <li>GET /internal/v1/clubs/{clubId}/chat-membership?userId=: 지금 클럽 멤버면 그 역할(LEADER, STAFF, MEMBER), 아니면
 *       NONE. 없거나 해체된 클럽은 404 CLUB_NOT_FOUND (PRD v2 BR-49).</li>
 *   <li>GET /internal/v1/clubs/{clubId}/summary: clubId, name, imageUrl(없으면 null). 없거나 해체된 클럽은 404
 *       CLUB_NOT_FOUND.</li>
 *   <li>GET /internal/v1/direct-chat/permission: 어느 한쪽이 없는 회원이면 USER_WITHDRAWN, 어느 쪽으로든 차단 관계면
 *       BLOCKED (BR-25), 아니면 allowed true에 reason null. 쿼리가 빠지면 400 INVALID_REQUEST. 자기 자신이면 허용으로
 *       답한다 (Nest가 CANNOT_REQUEST_SELF로 거른다). 없는 회원을 404가 아니라 USER_WITHDRAWN으로 답하는 것은 계약에
 *       없는 제안이라 확인이 필요하다.</li>
 *   <li>POST /internal/v1/notifications: MESSAGE_REQUEST_RECEIVED·ACCEPTED만 받고 (그 밖은 400 INVALID_REQUEST),
 *       받는 사람·actor가 없으면 404 USER_NOT_FOUND (계약에 없는 제안이라 확인이 필요하다). 문구의 이름은 actor의 지금 닉네임. 받는 사람이 메시지 요청
 *       알림을 껐으면 만들지 않고 201 {"notificationId": null}. 저장이 실패하면 500이고, 메시지 요청은 Nest가
 *       그대로 진행한다 (BR-26).</li>
 * </ul>
 */
package com.example.own.internal;
