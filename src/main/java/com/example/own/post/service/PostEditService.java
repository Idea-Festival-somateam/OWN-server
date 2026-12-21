package com.example.own.post.service;

import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostConditions;
import com.example.own.post.domain.PostPolicy;
import com.example.own.post.domain.PostStatus;
import com.example.own.post.dto.PostDetailResponse;
import com.example.own.post.dto.PostUpdateRequest;
import com.example.own.post.repository.PostRepository;
import com.example.own.user.domain.User;
import com.example.own.user.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 모집글 수정 (FR-POST-08). 제목, 설명, 정원, 참가 조건, 사진만 바꾼다. 일정과 장소는 일정 변경이 맡는다. */
@Service
public class PostEditService {

    private final PostRepository posts;
    private final UserRepository users;
    private final PostImageUrls postImageUrls;
    private final Clock clock;

    PostEditService(PostRepository posts, UserRepository users, PostImageUrls postImageUrls, Clock clock) {
        this.postImageUrls = postImageUrls;
        this.posts = posts;
        this.users = users;
        this.clock = clock;
    }

    /** @param userId 인증 토큰에서 꺼낸 사용자 ID */
    @Transactional
    public PostDetailResponse edit(long postId, long userId, PostUpdateRequest request) {
        // 정원 변경과 상태 전이가 다른 요청과 겹치지 않게 모집글 행을 먼저 잠근다 (PRD 13장)
        Post post = posts.findByIdForUpdate(postId)
                .orElseThrow(() -> new BusinessException(ErrorCode.POST_NOT_FOUND));
        if (!post.getAuthorId().equals(userId)) {
            throw new BusinessException(ErrorCode.NOT_POST_AUTHOR);
        }
        Instant now = clock.instant();
        // 종료·취소된 글은 바꿀 수 없다. 종료 시간이 지났으면 자동 종료 전이라도 종료로 본다 (BR-08)
        if (post.getStatus() == PostStatus.CANCELLED || post.getStatus() == PostStatus.ENDED
                || !now.isBefore(post.getEndAt())) {
            throw new BusinessException(ErrorCode.POST_NOT_EDITABLE);
        }

        // 하나라도 규칙에 어긋나면 아무것도 바꾸지 않는다
        PostConditions conditions = request.conditionsOrNull();
        if (request.capacity() != null) {
            PostPolicy.validateCapacityChange(request.capacity(), post.getConfirmedCount());
        }
        if (conditions != null) {
            PostPolicy.validateConditions(conditions);
        }
        if (request.imageUrls() != null) {
            postImageUrls.validate(post.getAuthorId(), request.imageUrls());
        }

        post.editContent(request.title() == null ? null : request.title().strip(), request.description());
        if (request.capacity() != null) {
            post.changeCapacity(request.capacity(), now);
        }
        if (conditions != null) {
            post.changeConditions(conditions);
        }
        if (request.imageUrls() != null) {
            post.replaceImages(request.imageUrls());
        }

        User author = users.findById(userId).orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        return PostDetailResponse.of(post, author, userId, now);
    }
}
