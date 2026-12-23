package com.example.own.block.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.own.event.EventPublisher;
import com.example.own.support.UserRows;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * 차단 저장과 이벤트(Outbox)는 한 트랜잭션이다. 이벤트를 저장하지 못하면 차단·해제도 남지 않아야
 * Nest가 모르는 차단이 생기지 않는다. 테스트 트랜잭션에 묶이지 않게 @Transactional 없이 돌리고 직접 지운다.
 */
@SpringBootTest
class BlockEventAtomicityTest {

    @Autowired
    BlockService blockService;

    @Autowired
    JdbcTemplate jdbc;

    @MockitoBean
    EventPublisher eventPublisher;

    long meId;
    long targetId;

    @BeforeEach
    void setUp() {
        meId = UserRows.insert(jdbc, "원자차단");
        targetId = UserRows.insert(jdbc, "원자상대");
        when(eventPublisher.publish(any())).thenThrow(new IllegalStateException("Outbox 저장 실패"));
    }

    @AfterEach
    void tearDown() {
        jdbc.update("delete from blocks where blocker_id in (?, ?)", meId, targetId);
        jdbc.update("delete from follows where follower_id in (?, ?)", meId, targetId);
        jdbc.update("delete from users where id in (?, ?)", meId, targetId);
    }

    @Test
    void 이벤트를_저장하지_못하면_차단도_저장되지_않는다() {
        assertThatThrownBy(() -> blockService.block(meId, targetId)).isInstanceOf(IllegalStateException.class);

        assertThat(blocks()).isZero();
    }

    @Test
    void 이벤트를_저장하지_못하면_차단도_풀리지_않는다() {
        jdbc.update("insert into blocks (blocker_id, blocked_id, blocked_at) values (?, ?, '2026-12-21 00:00:00')",
                meId, targetId);

        assertThatThrownBy(() -> blockService.unblock(meId, targetId)).isInstanceOf(IllegalStateException.class);

        assertThat(blocks()).isEqualTo(1);
    }

    // 교착은 H2에서 나지 않아서, 트랜잭션 안의 이벤트 저장이 한 번 교착으로 실패한 것으로 흉내 낸다
    @Test
    void 차단이_교착으로_되돌려지면_다시_차단한다() {
        doThrow(new CannotAcquireLockException("Deadlock found")).doReturn(null).when(eventPublisher).publish(any());

        blockService.block(meId, targetId);

        assertThat(blocks()).isEqualTo(1);
    }

    @Test
    void 차단_해제가_교착으로_되돌려지면_다시_푼다() {
        doThrow(new CannotAcquireLockException("Deadlock found")).doReturn(null).when(eventPublisher).publish(any());
        jdbc.update("insert into blocks (blocker_id, blocked_id, blocked_at) values (?, ?, '2026-12-21 00:00:00')",
                meId, targetId);

        blockService.unblock(meId, targetId);

        assertThat(blocks()).isZero();
        verify(eventPublisher, times(2)).publish(any());
    }

    private int blocks() {
        return jdbc.queryForObject("select count(*) from blocks where blocker_id = ? and blocked_id = ?",
                Integer.class, meId, targetId);
    }
}
