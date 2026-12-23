/**
 * AI 영상 등급: 동작 목록, 영상에서 뽑은 사진의 분석, 결과와 종목 등급. PRD v2 초안 BR-95~101, BR-103, BR-107, BR-109~111,
 * 기준표 PRD-v2-video-rubric.md, 계약 contracts/api/13-video-grade.md.
 * 사진은 저장하지 않는다. 업로드 임시 파일은 요청이 끝날 때, 메모리의 사진은 분석이 끝날 때 지운다.
 */
package com.example.own.video;
