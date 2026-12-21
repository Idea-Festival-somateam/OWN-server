package com.example.own.global.paging;

import java.util.List;

/**
 * 계속 쌓이는 목록의 커서 응답 (contracts/api/00-common.md 페이지네이션).
 * 첫 요청은 cursor 없이 보내고, 다음 요청에 받은 nextCursor를 그대로 넣는다. 다음이 없으면 nextCursor는 null.
 */
public record CursorResponse<T>(List<T> content, String nextCursor, boolean hasNext) {
}
