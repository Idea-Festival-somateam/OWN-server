package com.example.own.post.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.own.user.domain.Sport;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** 시간대 구간 (contracts/api/00-common.md TimeSlot). */
class TimeSlotTest {

    @Test
    void 시간대_구간의_경계는_PRD와_같다() {
        assertThat(TimeSlot.MORNING.hours()).containsExactly(6, 7, 8, 9, 10, 11);
        assertThat(TimeSlot.AFTERNOON.hours()).containsExactly(12, 13, 14, 15, 16, 17);
        assertThat(TimeSlot.EVENING.hours()).containsExactly(18, 19, 20, 21);
        assertThat(TimeSlot.NIGHT.hours()).containsExactly(22, 23, 0, 1, 2, 3, 4, 5);
    }

    @Test
    void 하루_24시간이_빠짐없이_겹치지_않게_나뉜다() {
        List<Integer> all = new ArrayList<>();
        for (TimeSlot slot : TimeSlot.values()) {
            all.addAll(slot.hours());
        }
        assertThat(all).hasSize(24).doesNotHaveDuplicates();
        for (int hour = 0; hour < 24; hour++) {
            assertThat(TimeSlot.of(hour).hours()).contains(hour);
        }
    }

    @Test
    void 경계_시각이_속한_시간대() {
        assertThat(TimeSlot.of(5)).isEqualTo(TimeSlot.NIGHT);
        assertThat(TimeSlot.of(6)).isEqualTo(TimeSlot.MORNING);
        assertThat(TimeSlot.of(11)).isEqualTo(TimeSlot.MORNING);
        assertThat(TimeSlot.of(12)).isEqualTo(TimeSlot.AFTERNOON);
        assertThat(TimeSlot.of(18)).isEqualTo(TimeSlot.EVENING);
        assertThat(TimeSlot.of(22)).isEqualTo(TimeSlot.NIGHT);
        assertThat(TimeSlot.of(0)).isEqualTo(TimeSlot.NIGHT);
    }

    @Test
    void 시가_범위_밖이면_거부한다() {
        assertThatThrownBy(() -> TimeSlot.of(24)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> TimeSlot.of(-1)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void 종목의_한국어_이름은_계약의_공통_값과_같다() {
        assertThat(Sport.BADMINTON.displayName()).isEqualTo("배드민턴");
        assertThat(Sport.TABLE_TENNIS.displayName()).isEqualTo("탁구");
        assertThat(Sport.CLIMBING.displayName()).isEqualTo("클라이밍");
        assertThat(Sport.OTHER.displayName()).isEqualTo("기타");
        assertThat(Sport.values()).hasSize(16);
    }
}
