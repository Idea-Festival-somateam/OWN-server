package com.example.own.internal.service;

import com.example.own.global.config.ClockConfig;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.internal.dto.ChatMembershipResponse;
import com.example.own.internal.dto.ChatMembershipResponse.ChatRole;
import com.example.own.internal.dto.InternalPostSummaryResponse;
import com.example.own.moderation.service.Timeouts;
import com.example.own.participation.domain.ParticipationStatus;
import com.example.own.participation.repository.ParticipationRepository;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostStatus;
import com.example.own.post.repository.PostRepository;
import java.time.Clock;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Nest가 단체 채팅방 입장·목록에 쓰는 모집글 정보 (PRD BR-21, contracts/api/07-server-to-server.md).
 * 상태는 저장된 값이 아니라 서버 시간 기준으로 다시 판단한다 (FR-STATE-03). 항상 DB의 최신 값으로 만든다.
 */
@Service
public class InternalPostService {

    private final PostRepository postRepository;
    private final ParticipationRepository participationRepository;
    private final Clock clock;
    private final Timeouts timeouts;

    public InternalPostService(PostRepository postRepository, ParticipationRepository participationRepository,
                               Clock clock, Timeouts timeouts) {
        this.timeouts = timeouts;
        this.postRepository = postRepository;
        this.participationRepository = participationRepository;
        this.clock = clock;
    }

    /**
     * 작성자면 AUTHOR, 확정 참가자면 PARTICIPANT, 그 밖(참가를 취소한 사람, 없는 회원 포함)은 NONE이다.
     * 모집이 취소된 글은 closed, 종료된 글은 readOnly다. 둘은 함께 true가 되지 않는다 (취소된 글은 종료로 바뀌지 않는다).
     *
     * @throws BusinessException POST_NOT_FOUND: 없거나 삭제된 글
     */
    @Transactional(readOnly = true)
    public ChatMembershipResponse chatMembership(long postId, long userId) {
        Post post = find(postId);
        Instant now = clock.instant();
        ChatRole role = role(post, userId);
        PostStatus status = post.effectiveState(now).status();
        return new ChatMembershipResponse(post.getId(), status, role != ChatRole.NONE, role,
                status == PostStatus.ENDED, status == PostStatus.CANCELLED,
                role == ChatRole.NONE ? null : timeouts.blockedUntil(userId, post.getClubId()));
    }

    /** @throws BusinessException POST_NOT_FOUND: 없거나 삭제된 글 */
    @Transactional(readOnly = true)
    public InternalPostSummaryResponse summary(long postId) {
        Post post = find(postId);
        return new InternalPostSummaryResponse(post.getId(), post.getAuthorId(), post.getTitle(),
                ClockConfig.toSeoul(post.getStartAt()), post.effectiveState(clock.instant()).status());
    }

    private ChatRole role(Post post, long userId) {
        if (post.getAuthorId() == userId) {
            return ChatRole.AUTHOR;
        }
        return participationRepository.existsByPostIdAndUserIdAndStatus(post.getId(), userId,
                ParticipationStatus.CONFIRMED) ? ChatRole.PARTICIPANT : ChatRole.NONE;
    }

    private Post find(long postId) {
        return postRepository.findById(postId).orElseThrow(() -> new BusinessException(ErrorCode.POST_NOT_FOUND));
    }
}
