package com.example.own.post.service;

import com.example.own.post.repository.PostRepository;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

/** 마감·종료 시간이 지난 모집글을 찾아 상태를 바꾼다 (FR-STATE-03, FR-STATE-04, BR-04, BR-08). */
@Service
public class PostStateService {

    private static final Logger log = LoggerFactory.getLogger(PostStateService.class);

    /** 한 번에 처리하는 최대 개수. 넘치면 다음 주기에 이어서 처리한다. */
    static final int BATCH_SIZE = 500;

    private final PostRepository posts;
    private final PostStateTransition transition;

    PostStateService(PostRepository posts, PostStateTransition transition) {
        this.posts = posts;
        this.transition = transition;
    }

    /**
     * @param now 서버 시간 (Clock 빈에서 구해 넘긴다. 테스트에서는 고정한 시간을 넣는다)
     * @return 마감 또는 종료로 바뀐 글의 수
     */
    public int process(Instant now) {
        List<Long> dueIds = posts.findDueIds(now, PageRequest.of(0, BATCH_SIZE));
        int changed = 0;
        for (long postId : dueIds) {
            try {
                if (transition.apply(postId, now) != PostStateTransition.Result.NONE) {
                    changed++;
                }
            } catch (RuntimeException e) {
                // 한 글의 실패가 나머지를 막지 않는다. 그 글은 롤백되어 다음 주기에 다시 시도된다. 종료 이벤트는 같은 트랜잭션에서 Outbox에 저장되므로 Redis 장애로는 사라지지 않는다
                log.error("모집글 자동 마감·종료 실패 postId={}", postId, e);
            }
        }
        return changed;
    }
}
