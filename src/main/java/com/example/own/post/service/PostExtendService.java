package com.example.own.post.service;

import com.example.own.club.service.ClubPostAccess;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostPolicy;
import com.example.own.post.dto.PostDetailResponse;
import com.example.own.post.repository.PostRepository;
import java.time.Clock;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 모집 연장: 마감만 미룬다 (PRD v2 BR-87). 모임 날짜는 {@link PostScheduleService}로 미룬다. */
@Service
public class PostExtendService {

    private final PostRepository posts;
    private final PostManagers managers;
    private final ClubPostAccess clubAccess;
    private final PostDetailAssembler assembler;
    private final Clock clock;

    PostExtendService(PostRepository posts, PostManagers managers, ClubPostAccess clubAccess,
                      PostDetailAssembler assembler, Clock clock) {
        this.posts = posts;
        this.managers = managers;
        this.clubAccess = clubAccess;
        this.assembler = assembler;
        this.clock = clock;
    }

    /** 모임 시간은 그대로라 참가자에게 알리지 않는다. */
    // 일정 변경처럼 글보다 클럽을 먼저 잠그려면 잠그기 전에 조회가 하나 있어서 READ COMMITTED여야 한다
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PostDetailResponse extend(long postId, long userId, Instant deadlineAt) {
        posts.findClubId(postId).ifPresent(clubAccess::lock);
        Post post = posts.findByIdForUpdate(postId)
                .orElseThrow(() -> new BusinessException(ErrorCode.POST_NOT_FOUND));
        managers.require(post, userId);

        Instant now = clock.instant();
        // 마감 시간이 지났는데 자동 마감 전이면 먼저 마감으로 맞춘다
        post.autoClose(now);
        if (!post.isDeadlineExtendable(now)) {
            throw new BusinessException(ErrorCode.DEADLINE_NOT_EXTENDABLE);
        }
        PostPolicy.validateExtension(now, post.getStartAt(), post.getDeadlineAt(), deadlineAt);
        post.extendDeadline(deadlineAt, now);
        return assembler.assemble(post, userId, now);
    }
}
