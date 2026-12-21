package com.example.own.post.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;

import com.example.own.event.OutboxRelay;
import com.example.own.event.RedisEventSender;
import com.example.own.post.domain.ClosedReason;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostConditions;
import com.example.own.post.domain.PostStatus;
import com.example.own.post.repository.PostRepository;
import com.example.own.support.UserRows;
import com.example.own.user.domain.Region;
import com.example.own.user.domain.Sport;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.config.ScheduledTaskHolder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** 정기 작업이 운영에서 실제로 등록되는지, 종료 이벤트가 Redis 장애에도 Outbox로 남는지 확인한다. */
@SpringBootTest(properties = {"own.event.outbox.retry-interval=PT0S"})
class PostStateSchedulingTest {

    static final Instant NOW = Instant.parse("2026-12-10T00:00:00Z");

    @Autowired
    ScheduledTaskHolder scheduledTasks;

    @Autowired
    PostStateService service;

    @Autowired
    OutboxRelay relay;

    @Autowired
    PostRepository posts;

    @Autowired
    JdbcTemplate jdbc;

    @MockitoBean
    RedisEventSender sender;

    long authorId;

    @BeforeEach
    void setUp() {
        reset(sender);
        jdbc.update("delete from outbox_event");
        authorId = UserRows.insert(jdbc, "author@example.com", "셔틀콕");
    }

    @AfterEach
    void cleanUp() {
        posts.deleteAll();
        jdbc.update("delete from outbox_event");
        jdbc.update("delete from users where id = ?", authorId);
    }

    @Test
    void 자동_마감_종료와_Outbox_재발행이_스케줄러에_등록되어_있다() {
        Set<String> names = scheduledTasks.getScheduledTasks().stream()
                .map(task -> task.toString())
                .collect(Collectors.toSet());

        assertThat(names).anyMatch(name -> name.contains("PostStateScheduler.run"));
        assertThat(names).anyMatch(name -> name.contains("OutboxRelay.retryPending"));
    }

    @Test
    void Redis가_끊긴_순간에_종료돼도_post_ended는_Outbox에_남아_다시_발행된다() {
        when(sender.send(anyString())).thenThrow(new IllegalStateException("redis down"));
        Instant start = NOW.minus(Duration.ofHours(5));
        Post post = Post.create(authorId, "제목", Sport.BADMINTON, null, Region.BUK_GU, "장소", start,
                start.plus(Duration.ofHours(2)), null, 6, PostConditions.NONE, List.of(), "설명",
                NOW.minusSeconds(86400));
        long id = posts.saveAndFlush(post).getId();
        jdbc.update("update posts set status = ?, closed_reason = ? where id = ?", PostStatus.CLOSED.name(),
                ClosedReason.DEADLINE.name(), id);

        assertThat(service.process(NOW)).isEqualTo(1);

        assertThat(posts.findById(id).orElseThrow().getStatus()).isEqualTo(PostStatus.ENDED);
        List<String> statuses = jdbc.queryForList("select status from outbox_event where type = 'post.ended'", String.class);
        assertThat(statuses).containsExactly("PENDING");

        // Redis가 돌아오면 같은 행이 다시 발행된다
        reset(sender);
        when(sender.send(anyString())).thenReturn(1L);
        relay.retryPending();

        assertThat(jdbc.queryForList("select status from outbox_event where type = 'post.ended'", String.class))
                .containsExactly("PUBLISHED");
    }
}
