package com.example.own.post.domain;

import static com.example.own.post.domain.ClosedReason.CAPACITY;
import static com.example.own.post.domain.ClosedReason.DEADLINE;
import static com.example.own.post.domain.PostStatus.CANCELLED;
import static com.example.own.post.domain.PostStatus.CLOSED;
import static com.example.own.post.domain.PostStatus.ENDED;
import static com.example.own.post.domain.PostStatus.OPEN;

/**
 * 모집글 상태가 바뀔 수 있는 경우의 전부 (PRD 6.2 허용되는 전이). 한 줄이 전이표의 한 칸이다.
 * 여기에 없는 전이는 {@link Post}가 거부한다 (6.3). 모집 취소와 종료에서는 어디로도 갈 수 없고,
 * 모집 완료(마감)에서 모집 중으로 가는 길은 {@link #SCHEDULE_REOPEN} 하나뿐이다.
 */
public enum PostTransition {

    /** 모집 중 + 참가 확정으로 정원 도달 → 모집 완료(정원) */
    CAPACITY_REACHED_BY_CONFIRM(OPEN, null, CLOSED, CAPACITY, false),
    /** 모집 중 + 마감 시간 도달 → 모집 완료(마감) */
    DEADLINE_REACHED(OPEN, null, CLOSED, DEADLINE, false),
    /** 모집 완료(정원) + 참가 취소 → 모집 중 (마감 시간 전) */
    PARTICIPANT_CANCELLED_REOPEN(CLOSED, CAPACITY, OPEN, null, true),
    /** 모집 완료(정원) + 정원 변경으로 자리가 남음 → 모집 중 (마감 시간 전) */
    CAPACITY_INCREASED_REOPEN(CLOSED, CAPACITY, OPEN, null, true),
    /** 모집 중 + 정원 변경으로 정원 = 확정 인원 → 모집 완료(정원) */
    CAPACITY_EQUALS_CONFIRMED(OPEN, null, CLOSED, CAPACITY, false),
    /** 모집 완료(마감) + 일정 변경이나 모집 연장으로 마감 시간이 미래가 됨 → 모집 중 (정원이 남고, 일정 변경이면 작성자가 재모집 선택) */
    SCHEDULE_REOPEN(CLOSED, DEADLINE, OPEN, null, true),
    /** 모집 중 + 일정 변경으로 마감 시간이 과거가 됨 → 모집 완료(마감) */
    SCHEDULE_DEADLINE_PASSED(OPEN, null, CLOSED, DEADLINE, false),
    /** 모집 중 + 작성자 취소(참가자 있음, 시작 전) → 모집 취소 */
    AUTHOR_CANCEL_FROM_OPEN(OPEN, null, CANCELLED, null, false),
    /** 모집 완료 + 작성자 취소(참가자 있음, 시작 전) → 모집 취소 */
    AUTHOR_CANCEL_FROM_CLOSED(CLOSED, null, CANCELLED, null, false),
    /** 모집 중 + 종료 시간 도달 → 종료 (자동 마감이 누락된 경우) */
    END_REACHED_FROM_OPEN(OPEN, null, ENDED, null, false),
    /** 모집 완료 + 종료 시간 도달 → 종료 */
    END_REACHED_FROM_CLOSED(CLOSED, null, ENDED, null, false);

    private final PostStatus from;
    /** null이면 모집 완료의 어떤 사유든 된다 */
    private final ClosedReason fromReason;
    private final PostStatus to;
    private final ClosedReason toReason;
    /** 모집 중으로 가는 전이는 현재 마감 시간이 미래일 때만 된다 (6.3) */
    private final boolean deadlineMustBeFuture;

    PostTransition(PostStatus from, ClosedReason fromReason, PostStatus to, ClosedReason toReason,
                   boolean deadlineMustBeFuture) {
        this.from = from;
        this.fromReason = fromReason;
        this.to = to;
        this.toReason = toReason;
        this.deadlineMustBeFuture = deadlineMustBeFuture;
    }

    boolean allowedFrom(PostStatus status, ClosedReason reason) {
        return status == from && (fromReason == null || fromReason == reason);
    }

    PostStatus to() {
        return to;
    }

    ClosedReason toReason() {
        return toReason;
    }

    boolean deadlineMustBeFuture() {
        return deadlineMustBeFuture;
    }
}
