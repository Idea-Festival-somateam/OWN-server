package com.example.own.post.service;

import com.example.own.event.EventPayload;
import com.example.own.event.EventPublisher;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.mypage.domain.ActivityType;
import com.example.own.mypage.service.ActivityRecorder;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostConditions;
import com.example.own.post.domain.PostPolicy;
import com.example.own.post.dto.PostCreateRequest;
import com.example.own.post.dto.PostDetailResponse;
import com.example.own.post.repository.PostRepository;
import com.example.own.user.domain.User;
import com.example.own.user.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 모집글 작성 (FR-POST-07). 규칙은 PostPolicy, 상태는 모집 중, 확정 인원은 작성자 1명이다. */
@Service
public class PostCreateService {

    private final PostRepository posts;
    private final UserRepository users;
    private final PostImageUrls postImageUrls;
    private final EventPublisher events;
    private final PostDetailAssembler assembler;
    private final ActivityRecorder activityRecorder;
    private final Clock clock;

    PostCreateService(PostRepository posts, UserRepository users, PostImageUrls postImageUrls,
                      EventPublisher events, PostDetailAssembler assembler, ActivityRecorder activityRecorder,
                      Clock clock) {
        this.activityRecorder = activityRecorder;
        this.postImageUrls = postImageUrls;
        this.posts = posts;
        this.users = users;
        this.events = events;
        this.assembler = assembler;
        this.clock = clock;
    }

    /** @param authorId 인증 토큰에서 꺼낸 사용자 ID */
    @Transactional
    public PostDetailResponse create(long authorId, PostCreateRequest request) {
        users.findById(authorId).orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));

        Instant now = clock.instant();
        Instant startAt = request.startAt().toInstant();
        Instant endAt = request.endAt().toInstant();
        Instant deadlineAt = request.deadlineAt() == null ? null : request.deadlineAt().toInstant();
        PostConditions conditions = request.conditionsOrNone();
        List<String> imageUrls = request.imageUrlsOrEmpty();

        PostPolicy.validateSchedule(now, startAt, endAt, deadlineAt);
        PostPolicy.validateCapacity(request.capacity());
        PostPolicy.validateConditions(conditions);
        postImageUrls.validate(authorId, imageUrls);
        String sportOther = PostPolicy.validateSportOther(request.sport(), request.sportOther());

        Post post = posts.save(Post.create(authorId, request.title().strip(), request.sport(), sportOther,
                request.region(), request.place().strip(), startAt, endAt, deadlineAt, request.capacity(),
                conditions, imageUrls, request.description(), now));
        // 커밋된 뒤에만 나간다. Nest가 받아서 단체 채팅방을 만든다 (BR-21).
        activityRecorder.record(authorId, ActivityType.POST_CREATED, post.getId(), now);
        events.publish(new EventPayload.PostCreated(post.getId(), authorId));
        return assembler.assemble(post, authorId, now);
    }
}
