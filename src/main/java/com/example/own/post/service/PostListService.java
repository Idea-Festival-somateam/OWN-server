package com.example.own.post.service;

import com.example.own.block.service.BlockQuery;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.global.error.ErrorResponse.Detail;
import com.example.own.global.page.PageResponse;
import com.example.own.post.domain.PostSearchCriteria;
import com.example.own.post.dto.PostSummaryResponse;
import com.example.own.post.repository.PostSearchRepository;
import com.example.own.user.domain.Region;
import com.example.own.user.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 모집글 목록·검색 (FR-POST-01~05). 로그인했으면 나와 차단 관계인 사람의 글은 뺀다. 어느 쪽이 차단했든 같다 (BR-25). */
@Service
public class PostListService {

    public static final int DEFAULT_SIZE = 20;
    public static final int DEFAULT_POPULAR_SIZE = 10;
    public static final int MAX_SIZE = 50;

    private final PostSearchRepository search;
    private final UserRepository users;
    private final PostSummaryAssembler assembler;
    private final BlockQuery blockQuery;
    private final Clock clock;

    PostListService(PostSearchRepository search, UserRepository users, PostSummaryAssembler assembler,
                    BlockQuery blockQuery, Clock clock) {
        this.search = search;
        this.users = users;
        this.assembler = assembler;
        this.blockQuery = blockQuery;
        this.clock = clock;
    }

    /** @param viewerId Access 토큰의 사용자 ID. 로그인하지 않았으면 null */
    @Transactional(readOnly = true)
    public PageResponse<PostSummaryResponse> list(PostSearchCriteria criteria, Long viewerId) {
        validate(criteria);
        Instant now = clock.instant();
        PostSearchRepository.Result result = search.search(criteria, blockedAuthorIds(viewerId), now);
        List<PostSummaryResponse> content = assembler.summaries(result.content(), now);
        return PageResponse.of(content, criteria.page(), criteria.size(), result.total());
    }

    /**
     * 홈의 인기 모집글 (FR-HOME-02, BR-24a). 모집 중인 글이 없으면 빈 배열이다.
     * 회원은 활동 지역의 글 중에서 고른다. 비회원과 활동 지역이 없는 회원은 전국 글 중에서 고른다.
     *
     * @param viewerId Access 토큰의 사용자 ID. 로그인하지 않았으면 null
     */
    @Transactional(readOnly = true)
    public List<PostSummaryResponse> popular(int size, Long viewerId) {
        validateSize(size);
        Instant now = clock.instant();
        return assembler.summaries(search.popular(size, activityRegions(viewerId), blockedAuthorIds(viewerId), now), now);
    }

    /** 회원의 활동 지역. 비회원이거나 토큰의 회원이 DB에 없으면 빈 목록(전국)이다 */
    private List<Region> activityRegions(Long viewerId) {
        if (viewerId == null) {
            return List.of();
        }
        return users.findById(viewerId).map(user -> List.copyOf(user.getRegions())).orElse(List.of());
    }

    /**
     * 그 사람이 주최한 모임 (FR-PROF-08, BR-28). 없는 회원이면 USER_NOT_FOUND다.
     * 보는 사람과 어느 쪽으로든 차단 관계면 에러가 아니라 빈 목록이다 (BR-25).
     *
     * @param viewerId Access 토큰의 사용자 ID. 로그인하지 않았으면 null
     */
    @Transactional(readOnly = true)
    public PageResponse<PostSummaryResponse> hosted(long userId, int page, int size, Long viewerId) {
        if (page < 0) {
            throw invalid("page");
        }
        validateSize(size);
        if (!users.existsById(userId)) {
            throw new BusinessException(ErrorCode.USER_NOT_FOUND);
        }
        if (viewerId != null && blockQuery.isBlockedBetween(viewerId, userId)) {
            return PageResponse.of(List.of(), page, size, 0);
        }
        Instant now = clock.instant();
        PostSearchRepository.Result result = search.hosted(userId, page, size, now);
        return PageResponse.of(assembler.summaries(result.content(), now), page, size, result.total());
    }

    /**
     * 홈의 팔로잉 모집글 (FR-HOME-03, BR-27). 내가 팔로우한 사람들의 모집 중인 글을 최신순으로 준다.
     * 팔로우한 사람이 없거나 글이 없으면 빈 배열이다. 나와 차단 관계인 사람의 글은 팔로우가 남아 있어도 뺀다 (BR-25).
     *
     * @param userId Access 토큰의 사용자 ID
     */
    @Transactional(readOnly = true)
    public PageResponse<PostSummaryResponse> following(long userId, int page, int size) {
        if (page < 0) {
            throw invalid("page");
        }
        validateSize(size);
        Instant now = clock.instant();
        PostSearchRepository.Result result = search.following(userId, blockedAuthorIds(userId), page, size, now);
        return PageResponse.of(assembler.summaries(result.content(), now), page, size, result.total());
    }

    /** 보는 사람과 어느 쪽으로든 차단 관계인 사람. 로그인하지 않았으면 뺄 사람이 없다. */
    private Set<Long> blockedAuthorIds(Long viewerId) {
        return viewerId == null ? Set.of() : blockQuery.relatedUserIds(viewerId);
    }

    /** 페이지 번호는 0 이상, 크기는 1~50 (PRD 13장). 날짜 범위는 시작이 끝보다 늦을 수 없다. */
    private static void validate(PostSearchCriteria c) {
        if (c.page() < 0) {
            throw invalid("page");
        }
        if (c.size() < 1 || c.size() > MAX_SIZE) {
            throw invalid("size");
        }
        if (c.dateFrom() != null && c.dateTo() != null && c.dateFrom().isAfter(c.dateTo())) {
            throw invalid("dateFrom");
        }
    }

    private static void validateSize(int size) {
        if (size < 1 || size > MAX_SIZE) {
            throw invalid("size");
        }
    }

    private static BusinessException invalid(String field) {
        return new BusinessException(ErrorCode.INVALID_REQUEST, List.of(new Detail(field, "INVALID")));
    }
}
