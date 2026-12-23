package com.example.own.club.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** 가입 신청의 만료 경계와 상태 바꾸기 (PRD v2 BR-38) */
class ClubJoinRequestTest {

    static final Instant CREATED = Instant.parse("2026-12-23T12:10:00Z");
    static final Instant EXPIRES = CREATED.plus(Duration.ofDays(7));

    @Test
    void 신청은_7일_뒤_그_시각부터_만료다() {
        ClubJoinRequest request = ClubJoinRequest.create(1, 2, CREATED);

        assertThat(request.getExpiresAt()).isEqualTo(EXPIRES);
        assertThat(request.isWaiting(EXPIRES.minusMillis(1))).isTrue();
        assertThat(request.isOverdue(EXPIRES.minusMillis(1))).isFalse();
        assertThat(request.isWaiting(EXPIRES)).isFalse();
        assertThat(request.isOverdue(EXPIRES)).isTrue();
    }

    @Test
    void 한_번_처리한_신청은_다시_처리할_수_없다() {
        ClubJoinRequest request = ClubJoinRequest.create(1, 2, CREATED);
        request.reject();

        assertThat(request.isWaiting(CREATED)).isFalse();
        assertThat(request.isOverdue(EXPIRES)).isFalse();
        assertThatThrownBy(request::approve).isInstanceOf(IllegalStateException.class);
        assertThat(request.getStatus()).isEqualTo(ClubJoinRequestStatus.REJECTED);
    }
}
