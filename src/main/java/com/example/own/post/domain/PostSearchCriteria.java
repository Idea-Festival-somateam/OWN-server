package com.example.own.post.domain;

import com.example.own.user.domain.Level;
import com.example.own.user.domain.Region;
import com.example.own.user.domain.Sport;
import java.time.LocalDate;
import java.util.List;

/**
 * 모집글 목록 조건 (contracts/api/03-posts.md GET /v1/posts). 비어 있거나 null인 조건은 걸지 않는다.
 *
 * @param q        검색어. 제목, 직접 입력한 종목 이름, 종목 이름(한국어)에 들어 있으면 찾는다
 * @param dateFrom 그 기간에 시작하는 모임. 둘 다 포함하고 한국 시간 날짜 기준이다
 * @param level    그 수준이 참가할 수 있는 모임 (수준 조건이 없는 모임 포함)
 */
public record PostSearchCriteria(
        String q,
        List<Region> regions,
        List<Sport> sports,
        LocalDate dateFrom,
        LocalDate dateTo,
        List<TimeSlot> timeSlots,
        Level level,
        PostStatusFilter status,
        PostSort sort,
        int page,
        int size) {
}
