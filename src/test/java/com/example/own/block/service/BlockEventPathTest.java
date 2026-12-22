package com.example.own.block.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mockingDetails;

import com.example.own.block.dto.BlockResponse;
import com.example.own.block.repository.BlockRepository;
import com.example.own.support.UserRows;
import com.jayway.jsonpath.JsonPath;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.stubbing.Answer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/**
 * 테스트 트랜잭션 없이 실제 EventPublisher로 차단 이벤트를 확인한다.
 * <ul>
 *   <li>유니크 제약에 걸리는 경로를 반드시 타게 해서, 되돌아간 저장의 user.blocked가 남지 않는지 본다.
 *       (동시성 테스트는 이 경로를 확률로만 탄다)</li>
 *   <li>실제 트랜잭션으로 차단·해제했을 때 이벤트가 하나씩 남는지 본다.</li>
 * </ul>
 */
@SpringBootTest
class BlockEventPathTest {

    @Autowired
    BlockService blockService;

    @Autowired
    JdbcTemplate jdbc;

    @MockitoSpyBean
    BlockRepository blockRepository;

    long meId;
    long targetId;
    long outboxBaseline;

    @BeforeEach
    void setUp() {
        outboxBaseline = jdbc.queryForObject("select coalesce(max(id), 0) from outbox_event", Long.class);
        meId = UserRows.insert(jdbc, "path-blocker@example.com", "경로차단");
        targetId = UserRows.insert(jdbc, "path-target@example.com", "경로상대");
    }

    @AfterEach
    void tearDown() {
        jdbc.update("delete from outbox_event where id > ?", outboxBaseline);
        jdbc.update("delete from blocks where blocker_id in (?, ?)", meId, targetId);
        jdbc.update("delete from follows where follower_id in (?, ?)", meId, targetId);
        jdbc.update("delete from users where id in (?, ?)", meId, targetId);
    }

    @Test
    void 유니크_제약에_걸리면_이벤트_없이_있던_차단을_돌려준다() {
        // 다른 요청이 먼저 저장한 상황: 행은 있지만 이 요청의 첫 조회는 아직 못 봤다
        jdbc.update("insert into blocks (blocker_id, blocked_id, blocked_at) values (?, ?, '2026-12-17 12:00:00+00:00')",
                meId, targetId);
        // 첫 조회만 비우고, 유니크 제약에 걸린 뒤의 조회는 실제 저장소로 보낸다 (저장소가 인터페이스라 callRealMethod는 못 쓴다)
        Answer<?> real = mockingDetails(blockRepository).getMockCreationSettings().getDefaultAnswer();
        AtomicBoolean first = new AtomicBoolean(true);
        doAnswer(invocation -> first.getAndSet(false) ? Optional.empty() : real.answer(invocation))
                .when(blockRepository).findWithBlocked(meId, targetId);

        BlockResponse response = blockService.block(meId, targetId);

        assertThat(response.userId()).isEqualTo(targetId);
        assertThat(response.blockedAt()).isEqualTo(OffsetDateTime.parse("2026-12-17T21:00:00+09:00"));
        assertThat(blocks()).isEqualTo(1);
        assertThat(events("user.blocked")).isEmpty();
    }

    @Test
    void 실제_트랜잭션으로_차단하고_풀면_이벤트가_하나씩_남는다() {
        blockService.block(meId, targetId);
        blockService.unblock(meId, targetId);
        blockService.unblock(meId, targetId); // 지울 차단이 없으니 이벤트도 없다

        assertThat(blocks()).isZero();
        assertThat(events("user.blocked")).hasSize(1);
        assertThat(events("user.unblocked")).hasSize(1);
    }

    private int blocks() {
        return jdbc.queryForObject("select count(*) from blocks where blocker_id = ? and blocked_id = ?",
                Integer.class, meId, targetId);
    }

    private List<String> events(String type) {
        return jdbc.queryForList("select message from outbox_event where id > ? and type = ?",
                        String.class, outboxBaseline, type).stream()
                .filter(message -> ((Number) JsonPath.read(message, "$.payload.blockerId")).longValue() == meId
                        && ((Number) JsonPath.read(message, "$.payload.blockedId")).longValue() == targetId)
                .toList();
    }
}
