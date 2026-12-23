/**
 * AI 검사에서 걸린 횟수, 타임아웃, 해제 요청, 걸린 글 보관. PRD v2 BR-77, BR-79~BR-85, contracts/api/11-moderation.md
 * 글이 걸리는지 판단하는 AI(Claude) 호출은 ContentModerator 뒤에 있다. 댓글 검사(BR-74)는 review가 저장하기 전에 부른다.
 */
package com.example.own.moderation;
