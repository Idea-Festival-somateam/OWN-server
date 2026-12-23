package com.example.own.post.service;

import com.example.own.post.repository.PostRepository;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

/** 마감 24시간 전에 확정 인원이 정원의 절반보다 적은 모집글의 작성자에게 알린다 (PRD v2 BR-86). */
@Service
public class PostShortageService {

    private static final Logger log = LoggerFactory.getLogger(PostShortageService.class);

    /** 한 번에 처리하는 최대 개수. 넘치면 다음 주기에 이어서 처리한다. */
    static final int BATCH_SIZE = 500;

    private final PostRepository posts;
    private final PostShortageNotifier notifier;

    PostShortageService(PostRepository posts, PostShortageNotifier notifier) {
        this.posts = posts;
        this.notifier = notifier;
    }

    /**
     * @param now 서버 시간 (Clock 빈에서 구해 넘긴다)
     * @return 알린 글의 수
     */
    public int process(Instant now) {
        int notified = 0;
        for (long postId : posts.findShortageCheckIds(now, PageRequest.of(0, BATCH_SIZE))) {
            try {
                if (notifier.check(postId, now)) {
                    notified++;
                }
            } catch (RuntimeException e) {
                // 한 글의 실패가 나머지를 막지 않는다. 다음 주기에 다시 시도한다
                log.error("인원 부족 알림 실패 postId={}", postId, e);
            }
        }
        return notified;
    }
}
