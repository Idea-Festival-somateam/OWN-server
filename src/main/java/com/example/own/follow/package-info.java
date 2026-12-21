/**
 * 팔로우, 팔로워·팔로잉 목록. PRD BR-27, FR-PROF-06·07, contracts/api/02-profile.md
 *
 * <p>다른 도메인은 {@link com.example.own.follow.service.FollowQuery}로 팔로워·팔로잉 수와 팔로우 여부를 읽는다
 * (프로필 GET /v1/me, GET /v1/users/{userId}).
 *
 * <p>목록에서 정한 것 (2026-12-21, 계약에 없던 부분): 없는 사용자는 404 USER_NOT_FOUND, 보는 사람과 어느 쪽으로든
 * 차단 관계인 사람은 목록에서 뺀다. 수는 차단과 상관없이 센다. 순서는 최근에 팔로우한 순이다.
 */
package com.example.own.follow;
