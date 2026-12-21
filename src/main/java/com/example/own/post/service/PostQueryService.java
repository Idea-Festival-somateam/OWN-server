package com.example.own.post.service;

import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.post.domain.Post;
import com.example.own.post.dto.PostDetailResponse;
import com.example.own.post.repository.PostRepository;
import com.example.own.user.domain.User;
import com.example.own.user.repository.UserRepository;
import java.time.Clock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 모집글 조회 (FR-POST-06). */
@Service
public class PostQueryService {

    private final PostRepository posts;
    private final UserRepository users;
    private final Clock clock;

    PostQueryService(PostRepository posts, UserRepository users, Clock clock) {
        this.posts = posts;
        this.users = users;
        this.clock = clock;
    }

    /**
     * 모집글 상세. 삭제된 글(DB에서 지워진 글)은 POST_NOT_FOUND, 모집 취소된 글은 CANCELLED로 조회된다.
     *
     * @param viewerId 보는 사람. 로그인하지 않았으면 null
     */
    @Transactional(readOnly = true)
    public PostDetailResponse detail(long postId, Long viewerId) {
        Post post = posts.findById(postId).orElseThrow(() -> new BusinessException(ErrorCode.POST_NOT_FOUND));
        User author = users.findById(post.getAuthorId())
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        return PostDetailResponse.of(post, author, viewerId, clock.instant());
    }
}
