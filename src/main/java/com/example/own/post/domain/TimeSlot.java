package com.example.own.post.domain;

import java.util.ArrayList;
import java.util.List;

/** 시간대 (contracts/api/00-common.md). 모임 시작 시각(한국 시간)이 속한 구간이다. */
public enum TimeSlot {
    /** 6~12시 */
    MORNING(6, 12),
    /** 12~18시 */
    AFTERNOON(12, 18),
    /** 18~22시 */
    EVENING(18, 22),
    /** 22~6시 (자정을 넘는다) */
    NIGHT(22, 6);

    private final int fromHour;
    private final int toHour;

    TimeSlot(int fromHour, int toHour) {
        this.fromHour = fromHour;
        this.toHour = toHour;
    }

    /** 이 구간에 속하는 시(0~23). 시작 시각의 시가 이 목록에 있으면 이 시간대다. */
    public List<Integer> hours() {
        List<Integer> hours = new ArrayList<>();
        for (int h = fromHour; h != toHour; h = (h + 1) % 24) {
            hours.add(h);
        }
        return hours;
    }

    public static TimeSlot of(int hour) {
        for (TimeSlot slot : values()) {
            if (slot.hours().contains(hour)) {
                return slot;
            }
        }
        throw new IllegalArgumentException("0~23이 아닌 시: " + hour);
    }
}
