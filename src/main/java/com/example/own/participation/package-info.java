/**
 * 참가 신청·취소, 참가자 목록. PRD BR-09~12 (정원은 DB 수준에서 막는다), contracts/api/03-posts.md
 *
 * <p>참가 신청은 모집글 행을 잠근 뒤 조건을 확인하고 확정한다. 운동 수준은 프로필의 관심 종목에서 {@link com.example.own.participation.service.SportLevels}로 읽는다.
 */
package com.example.own.participation;
