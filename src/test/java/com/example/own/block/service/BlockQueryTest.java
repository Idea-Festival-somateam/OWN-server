package com.example.own.block.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.own.support.UserRows;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** 다른 도메인이 쓰는 차단 관계 확인 (PRD BR-25). 차단은 방향이 있지만 여기서는 어느 쪽으로든 본다. */
@SpringBootTest
@Transactional
class BlockQueryTest {

    @Autowired
    BlockQuery blockQuery;

    @Autowired
    BlockService blockService;

    @Autowired
    JdbcTemplate jdbc;

    long me;
    long other;
    long third;

    @BeforeEach
    void setUp() {
        me = UserRows.insert(jdbc, "me@example.com", "나");
        other = UserRows.insert(jdbc, "other@example.com", "상대");
        third = UserRows.insert(jdbc, "third@example.com", "제삼자");
    }

    private void block(long blocker, long blocked) {
        jdbc.update("insert into blocks (blocker_id, blocked_id, blocked_at) values (?, ?, ?)",
                blocker, blocked, Timestamp.from(Instant.parse("2026-12-20T00:00:00Z")));
    }

    // --- isBlockedBetween ---

    @Test
    void 차단이_없으면_false() {
        assertThat(blockQuery.isBlockedBetween(me, other)).isFalse();
    }

    @Test
    void 내가_차단했으면_양쪽_순서_모두_true() {
        block(me, other);

        assertThat(blockQuery.isBlockedBetween(me, other)).isTrue();
        assertThat(blockQuery.isBlockedBetween(other, me)).isTrue();
    }

    @Test
    void 상대가_나를_차단했어도_true() {
        block(other, me);

        assertThat(blockQuery.isBlockedBetween(me, other)).isTrue();
    }

    @Test
    void 서로_차단해도_true() {
        block(me, other);
        block(other, me);

        assertThat(blockQuery.isBlockedBetween(me, other)).isTrue();
    }

    @Test
    void 다른_사람끼리의_차단은_상관없다() {
        block(other, third);

        assertThat(blockQuery.isBlockedBetween(me, other)).isFalse();
        assertThat(blockQuery.isBlockedBetween(me, third)).isFalse();
    }

    @Test
    void 같은_사람이면_false() {
        assertThat(blockQuery.isBlockedBetween(me, me)).isFalse();
    }

    @Test
    void 차단을_해제하면_false가_된다() {
        blockService.block(me, other);
        assertThat(blockQuery.isBlockedBetween(me, other)).isTrue();

        blockService.unblock(me, other);

        assertThat(blockQuery.isBlockedBetween(me, other)).isFalse();
    }

    @Test
    void 한쪽만_해제하면_반대쪽_차단이_남아_true() {
        block(me, other);
        block(other, me);

        blockService.unblock(me, other);

        assertThat(blockQuery.isBlockedBetween(me, other)).isTrue();
    }

    // --- blockedAmong ---

    @Test
    void 목록에서_어느_쪽으로든_차단_관계인_사람만_돌려준다() {
        long fourth = UserRows.insert(jdbc, "fourth@example.com", "넷째");
        block(me, other);
        block(third, me);

        assertThat(blockQuery.blockedAmong(me, List.of(other, third, fourth))).containsExactlyInAnyOrder(other, third);
    }

    @Test
    void 빈_목록이면_빈_결과() {
        block(me, other);

        assertThat(blockQuery.blockedAmong(me, List.of())).isEmpty();
    }

    @Test
    void 목록에_없는_사람은_차단했어도_돌려주지_않는다() {
        block(me, other);

        assertThat(blockQuery.blockedAmong(me, List.of(third))).isEmpty();
    }

    @Test
    void 중복과_null과_자기_자신은_무시한다() {
        block(me, other);

        assertThat(blockQuery.blockedAmong(me, Arrays.asList(other, other, null, me))).containsExactly(other);
    }

    @Test
    void 서로_차단했어도_한_번만_돌려준다() {
        block(me, other);
        block(other, me);

        assertThat(blockQuery.blockedAmong(me, List.of(other))).containsExactly(other);
    }

    @Test
    void 목록이_길면_나눠서_조회해도_빠짐없이_찾는다() {
        long last = UserRows.insert(jdbc, "last@example.com", "마지막");
        block(last, me);
        List<Long> ids = new ArrayList<>();
        // 없는 사용자 번호로 한 묶음을 넘기고, 차단 관계인 사람을 다음 묶음에 둔다
        for (long i = 0; i < BlockQuery.CHUNK_SIZE + 10; i++) {
            ids.add(9_000_000L + i);
        }
        ids.add(other);
        ids.add(last);
        block(me, other);

        assertThat(blockQuery.blockedAmong(me, ids)).containsExactlyInAnyOrder(other, last);
    }

    // --- relatedUserIds ---

    @Test
    void 내가_차단한_사람과_나를_차단한_사람을_모두_돌려준다() {
        long fourth = UserRows.insert(jdbc, "fourth@example.com", "넷째");
        block(me, other);
        block(third, me);
        block(other, fourth);

        assertThat(blockQuery.relatedUserIds(me)).containsExactlyInAnyOrder(other, third);
    }

    @Test
    void 차단_관계가_없으면_비어_있다() {
        block(other, third);

        assertThat(blockQuery.relatedUserIds(me)).isEmpty();
    }

    @Test
    void 서로_차단해도_한_번만_들어간다() {
        block(me, other);
        block(other, me);

        assertThat(blockQuery.relatedUserIds(me)).containsExactly(other);
    }
}
