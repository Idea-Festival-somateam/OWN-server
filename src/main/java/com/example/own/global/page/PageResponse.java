package com.example.own.global.page;

import java.util.List;

/** 페이지 번호 방식의 목록 응답 (contracts/api/00-common.md 페이지네이션). page는 0부터다. */
public record PageResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages, boolean hasNext) {

    public static <T> PageResponse<T> of(List<T> content, int page, int size, long totalElements) {
        int totalPages = (int) ((totalElements + size - 1) / size);
        return new PageResponse<>(content, page, size, totalElements, totalPages, page + 1 < totalPages);
    }
}
