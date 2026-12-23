/**
 * 앱 내 알림, 알림 설정. PRD BR-26, contracts/api/05-mypage-notification.md
 *
 * <h2>다른 도메인에서 알림 만들기</h2>
 * 알림이 따르는 작업의 트랜잭션 안에서 {@link com.example.own.notification.service.NotificationSender#send}를 부른다.
 * <pre>{@code
 * notificationSender.send(NotificationMessage.participationConfirmed(authorId, postId, post.getTitle(), nickname));
 * }</pre>
 * <ul>
 *   <li>본 작업이 커밋된 뒤에 알림 전용 스레드가 새 트랜잭션으로 만든다. 롤백되면 만들지 않는다. 요청 스레드에서 만들면
 *       본 작업의 DB 커넥션을 쥔 채 하나를 더 기다려서, 요청이 몰릴 때 커넥션 풀이 멈춘다.</li>
 *   <li>알림 만들기가 실패해도 본 작업은 되돌리지 않고 예외도 던지지 않는다 (로그만 남긴다).</li>
 *   <li>받는 사람마다 한 번씩 부른다 (예: 일정 변경은 확정 참가자 수만큼).</li>
 *   <li>종류와 받는 사람: 참가 확정·참가 취소·모집 마감 → 작성자, 일정 변경·모집 취소 → 확정 참가자,
 *       메시지 요청 받음·수락됨 → Nest가 내부 API로 (BR-26). 클럽 알림은 PRD v2 BR-108을 따른다.</li>
 *   <li>문구는 {@link com.example.own.notification.service.NotificationMessage}에서만 정한다.
 *       일정 변경은 계약 예시를 따랐고 나머지는 제안이다 (팀 확인 필요).</li>
 * </ul>
 *
 * <h2>알림 목록·읽음 (FR-NOTI-04, FR-NOTI-05)</h2>
 * GET /v1/notifications(커서, 최신순), GET /v1/notifications/unread-count, PATCH /v1/notifications/{id}/read,
 * POST /v1/notifications/read-all. 모두 Access 토큰의 사용자 알림만 다룬다. 남의 알림이나 없는 알림을 읽으면
 * NOTIFICATION_NOT_FOUND. 이미 읽은 알림을 다시 읽거나 안 읽은 알림이 없을 때 모두 읽음은 그대로 204다.
 *
 * <h2>알림 설정 (FR-NOTI-06)</h2>
 * GET·PUT /v1/me/notification-settings. 필수 알림(NotificationType.isRequired)은 끌 수 없어서 false로 보내면
 * REQUIRED_NOTIFICATION이고 저장하지 않는다. 저장한 적 없는 회원은 모두 켜져 있다. 받는 사람이 끈 종류는
 * NotificationSender가 만들지 않는다 (create는 null). chatBanner는 앱이 쓰는 값이라 저장만 한다.
 * 할 일: 회원 탈퇴를 만들 때 이 회원의 알림과 설정 행을 어떻게 할지 정한다 (users FK는 두지 않았다).
 */
package com.example.own.notification;
