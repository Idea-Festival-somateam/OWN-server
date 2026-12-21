package com.example.own.follow.service;

import com.example.own.block.service.BlockQuery;
import com.example.own.follow.domain.Follow;
import com.example.own.follow.dto.FollowUserResponse;
import com.example.own.follow.repository.FollowRepository;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.global.paging.CursorResponse;
import com.example.own.global.paging.IdCursor;
import com.example.own.user.domain.User;
import com.example.own.user.repository.UserRepository;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 팔로워·팔로잉 목록 (PRD FR-PROF-07, BR-27, BR-25, contracts/api/02-profile.md).
 * 회원 누구나 누구의 목록이든 볼 수 있다. 최근에 팔로우한 순이다.
 *
 * <p>2026-12-21에 정한 것 (계약에 없던 부분):
 * <ul>
 *   <li>없는 사용자의 목록은 404 USER_NOT_FOUND.</li>
 *   <li>보는 사람과 어느 쪽으로든 차단 관계인 사람은 목록에서 뺀다. 차단 관계인 상대의 목록 자체는 볼 수 있다
 *       (공개 프로필을 볼 수 있는 것과 같다). 팔로워·팔로잉 수는 빼지 않고 센다.</li>
 * </ul>
 */
@Service
@Transactional(readOnly = true)
public class FollowListService {

    private final FollowRepository followRepository;
    private final UserRepository userRepository;
    private final BlockQuery blockQuery;

    public FollowListService(FollowRepository followRepository, UserRepository userRepository, BlockQuery blockQuery) {
        this.followRepository = followRepository;
        this.userRepository = userRepository;
        this.blockQuery = blockQuery;
    }

    /**
     * userId를 팔로우하는 사람들.
     *
     * @param viewerId Access 토큰의 사용자 ID
     * @throws BusinessException INVALID_REQUEST: 서버가 만든 커서가 아닐 때. USER_NOT_FOUND: 없는 사용자
     */
    public CursorResponse<FollowUserResponse> followers(long viewerId, long userId, String cursor, int size) {
        Long beforeId = IdCursor.decode(cursor);
        requireUser(userId);
        List<Follow> rows = followRepository.findFollowerPage(
                userId, beforeId, blockQuery.relatedUserIds(viewerId), Limit.of(size + 1));
        return toPage(viewerId, rows, size, Follow::getFollower);
    }

    /**
     * userId가 팔로우하는 사람들.
     *
     * @param viewerId Access 토큰의 사용자 ID
     * @throws BusinessException INVALID_REQUEST: 서버가 만든 커서가 아닐 때. USER_NOT_FOUND: 없는 사용자
     */
    public CursorResponse<FollowUserResponse> followings(long viewerId, long userId, String cursor, int size) {
        Long beforeId = IdCursor.decode(cursor);
        requireUser(userId);
        List<Follow> rows = followRepository.findFollowingPage(
                userId, beforeId, blockQuery.relatedUserIds(viewerId), Limit.of(size + 1));
        return toPage(viewerId, rows, size, Follow::getFollowee);
    }

    private void requireUser(long userId) {
        if (!userRepository.existsById(userId)) {
            throw new BusinessException(ErrorCode.USER_NOT_FOUND);
        }
    }

    /** 한 개 더 읽어 다음 페이지가 있는지 본다. isFollowing은 페이지의 사람들을 한 번에 조회한다. */
    private CursorResponse<FollowUserResponse> toPage(long viewerId, List<Follow> rows, int size,
                                                      Function<Follow, User> person) {
        boolean hasNext = rows.size() > size;
        List<Follow> page = hasNext ? rows.subList(0, size) : rows;
        List<User> users = page.stream().map(person).toList();
        Set<Long> following = users.isEmpty()
                ? Set.of()
                : new HashSet<>(followRepository.findFolloweeIdsIn(
                        viewerId, users.stream().map(User::getId).toList()));
        List<FollowUserResponse> content = users.stream()
                .map(user -> FollowUserResponse.of(user, following.contains(user.getId())))
                .toList();
        String nextCursor = hasNext ? IdCursor.encode(page.getLast().getId()) : null;
        return new CursorResponse<>(content, nextCursor, hasNext);
    }
}
