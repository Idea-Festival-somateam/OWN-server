package com.example.own.follow.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.own.block.service.BlockQuery;
import com.example.own.follow.repository.FollowRepository;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.user.domain.User;
import com.example.own.user.repository.UserRepository;
import java.time.Clock;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;

/** MySQL이 교착을 풀려고 되돌린 저장·삭제를 다시 하는지. 교착은 H2에서 나지 않아서 저장소를 흉내 낸다. */
class FollowDeadlockRetryTest {

    static final long ME = 1;
    static final long TARGET = 2;
    static final CannotAcquireLockException DEADLOCK = new CannotAcquireLockException("Deadlock found");

    final FollowRepository follows = mock(FollowRepository.class);
    final UserRepository users = mock(UserRepository.class);
    final BlockQuery blocks = mock(BlockQuery.class);
    final FollowService service = new FollowService(follows, users, blocks, Clock.systemUTC());

    @BeforeEach
    void setUp() {
        when(users.findById(any())).thenReturn(Optional.of(mock(User.class)));
    }

    @Test
    void 팔로우_저장이_교착이면_다시_저장한다() {
        when(follows.saveAndFlush(any())).thenThrow(DEADLOCK).thenReturn(null);

        assertThat(service.follow(ME, TARGET).following()).isTrue();

        verify(follows, times(2)).saveAndFlush(any());
    }

    @Test
    void 다시_저장할_때_같은_팔로우가_먼저_저장됐으면_성공이다() {
        when(follows.existsFollow(ME, TARGET)).thenReturn(false, true);
        when(follows.saveAndFlush(any())).thenThrow(DEADLOCK)
                .thenThrow(new DataIntegrityViolationException("uk_follows_follower_followee"));

        assertThat(service.follow(ME, TARGET).following()).isTrue();
    }

    @Test
    void 저장하는_사이_차단됐으면_지우기가_교착이어도_지우고_거절한다() {
        when(blocks.isBlockedBetween(ME, TARGET)).thenReturn(false, true);
        when(follows.deleteBetween(ME, TARGET)).thenThrow(DEADLOCK).thenReturn(1);

        assertThatThrownBy(() -> service.follow(ME, TARGET))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.BLOCKED_USER));

        verify(follows, times(2)).deleteBetween(ME, TARGET);
    }

    @Test
    void 차단할_때_팔로우_끊기가_교착이면_다시_끊는다() {
        when(follows.deleteBetween(ME, TARGET)).thenThrow(DEADLOCK).thenReturn(1);

        service.cutBetween(ME, TARGET);

        verify(follows, times(2)).deleteBetween(ME, TARGET);
    }

    @Test
    void 팔로우_취소가_교착이면_다시_지운다() {
        when(follows.deleteFollow(ME, TARGET)).thenThrow(DEADLOCK).thenReturn(1);

        assertThat(service.unfollow(ME, TARGET).following()).isFalse();

        verify(follows, times(2)).deleteFollow(ME, TARGET);
    }
}
