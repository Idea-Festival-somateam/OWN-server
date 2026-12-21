package com.example.own.mypage.service;

import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.global.error.ErrorResponse.Detail;
import com.example.own.global.page.PageResponse;
import com.example.own.mypage.domain.ParticipationScope;
import com.example.own.mypage.dto.MyParticipationResponse;
import com.example.own.mypage.repository.MyParticipationRepository;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostStatus;
import com.example.own.post.domain.PostStatusFilter;
import com.example.own.post.dto.PostSummaryResponse;
import com.example.own.post.repository.PostSearchRepository;
import com.example.own.post.service.PostListService;
import com.example.own.post.service.PostSummaryAssembler;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 내 모집글(FR-MY-01)과 내 참가 모임(FR-MY-02). 로그인한 본인 것만 준다. */
@Service
public class MyPageService {

    private final PostSearchRepository posts;
    private final MyParticipationRepository participations;
    private final PostSummaryAssembler assembler;
    private final Clock clock;

    MyPageService(PostSearchRepository posts, MyParticipationRepository participations,
                  PostSummaryAssembler assembler, Clock clock) {
        this.posts = posts;
        this.participations = participations;
        this.assembler = assembler;
        this.clock = clock;
    }

    /**
     * @param userId 인증 토큰에서 꺼낸 사용자 ID
     * @param status 생략(null)하면 모집 취소까지 전부
     */
    @Transactional(readOnly = true)
    public PageResponse<PostSummaryResponse> myPosts(long userId, PostStatus status, int page, int size) {
        validate(page, size);
        Instant now = clock.instant();
        PostSearchRepository.Result result =
                posts.mine(userId, status == null ? null : PostStatusFilter.valueOf(status.name()), page, size, now);
        return PageResponse.of(assembler.summaries(result.content(), now), page, size, result.total());
    }

    @Transactional(readOnly = true)
    public PageResponse<MyParticipationResponse> myParticipations(long userId, ParticipationScope scope, int page,
                                                                   int size) {
        validate(page, size);
        Instant now = clock.instant();
        MyParticipationRepository.Result result = participations.find(userId, scope, page, size, now);
        Map<Long, PostSummaryResponse> summaries = assembler
                .summaries(result.content().stream().map(MyParticipationRepository.Row::post).toList(), now).stream()
                .collect(Collectors.toMap(PostSummaryResponse::postId, Function.identity(), (a, b) -> a));
        List<MyParticipationResponse> content = result.content().stream()
                .filter(row -> summaries.containsKey(row.post().getId()))
                .map(row -> new MyParticipationResponse(row.participation().getId(), row.participation().getStatus(),
                        summaries.get(row.post().getId()), null))
                .toList();
        return PageResponse.of(content, page, size, result.total());
    }

    /** 페이지 번호는 0 이상, 크기는 1~50 (PRD 13장). */
    private static void validate(int page, int size) {
        if (page < 0) {
            throw invalid("page");
        }
        if (size < 1 || size > PostListService.MAX_SIZE) {
            throw invalid("size");
        }
    }

    private static BusinessException invalid(String field) {
        return new BusinessException(ErrorCode.INVALID_REQUEST, List.of(new Detail(field, "INVALID")));
    }
}
