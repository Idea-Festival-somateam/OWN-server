/**
 * 차단, 차단 목록, 차단 해제. PRD BR-25, contracts/api/05-mypage-notification.md
 *
 * <p>다른 도메인은 {@link com.example.own.block.service.BlockQuery}로 차단 관계를 확인한다. 모두 '어느 쪽으로든' 차단을 본다.
 * <ul>
 *   <li>{@code isBlockedBetween(a, b)}: 두 사람. 참가 신청(BLOCKED_USER), 팔로우·메시지 요청을 막을 때</li>
 *   <li>{@code blockedAmong(userId, ids)}: 이미 가져온 목록에서 거를 때 (참가자, 추천 후보 등)</li>
 *   <li>{@code relatedUserIds(userId)}: 목록 쿼리의 WHERE에서 처음부터 뺄 때 (모집글 목록·검색, 홈 피드)</li>
 * </ul>
 * 차단 이벤트: 차단이 새로 저장되면 user.blocked, 실제로 지워지면 user.unblocked를 보낸다 ({@link com.example.own.block.service.BlockService}).
 */
package com.example.own.block;
