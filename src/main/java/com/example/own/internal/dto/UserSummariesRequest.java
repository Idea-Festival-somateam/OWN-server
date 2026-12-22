package com.example.own.internal.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * POST /internal/v1/users/summaries 요청 (contracts/api/07-server-to-server.md).
 *
 * @param userIds 한 번에 최대 {@link #MAX_SIZE}명. 비어 있어도 된다 (빈 배열을 돌려준다)
 */
public record UserSummariesRequest(@NotNull @Size(max = MAX_SIZE) List<@NotNull Long> userIds) {

    /** 채팅 메시지 한 페이지(최대 50개)의 보낸 사람을 넉넉히 담는 크기. 계약에 없는 제안 값이라 확인이 필요하다 (PR #33 참고) */
    public static final int MAX_SIZE = 100;
}
