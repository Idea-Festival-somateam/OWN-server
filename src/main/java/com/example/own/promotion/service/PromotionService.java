package com.example.own.promotion.service;

import com.example.own.club.service.ClubPostAccess;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.notification.service.NotificationMessage;
import com.example.own.notification.service.PromotionInbox;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostStatus;
import com.example.own.post.repository.PostRepository;
import com.example.own.promotion.domain.Promotion;
import com.example.own.promotion.domain.PromotionAudience;
import com.example.own.promotion.dto.PromotionResponse;
import com.example.own.promotion.dto.PromotionStatusResponse;
import com.example.own.promotion.repository.PromotionRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 홍보 상태와 보내기 (PRD v2 BR-88~92, contracts/api/12-promotion.md). */
@Service
public class PromotionService {

    private final PostRepository posts;
    private final PromotionRepository promotions;
    private final PromotionTargets targets;
    private final ClubPostAccess clubs;
    private final PromotionInbox inbox;
    private final Clock clock;

    PromotionService(PostRepository posts, PromotionRepository promotions, PromotionTargets targets,
                     ClubPostAccess clubs, PromotionInbox inbox, Clock clock) {
        this.posts = posts;
        this.promotions = promotions;
        this.targets = targets;
        this.clubs = clubs;
        this.inbox = inbox;
        this.clock = clock;
    }

    /**
     * 보낼 홍보
     *
     * @param senderId    보내는 사람. 자동 홍보면 작성자
     * @param aiGenerated AI가 쓴 문구 그대로인지
     */
    record Order(long postId, long senderId, Set<PromotionAudience> audiences, String message, boolean auto,
                 boolean aiGenerated) {
    }

    /** @throws BusinessException POST_NOT_FOUND, NOT_POST_AUTHOR, NOT_CLUB_STAFF */
    @Transactional(readOnly = true)
    public PromotionStatusResponse status(long postId, long userId) {
        Post post = posts.findById(postId).orElseThrow(PromotionService::postNotFound);
        requirePromoter(post, userId);
        Instant now = clock.instant();
        Set<PromotionAudience> available = isOpen(post, now) ? allowedAudiences(post)
                : EnumSet.noneOf(PromotionAudience.class);
        Map<PromotionAudience, Integer> counts = targets.expectedCounts(post, userId, available, now);
        return new PromotionStatusResponse(postId, false,
                promotions.findById(postId).map(PromotionResponse::from).orElse(null),
                Arrays.stream(PromotionAudience.values())
                        .map(type -> new PromotionStatusResponse.Audience(type, available.contains(type),
                                counts.getOrDefault(type, 0)))
                        .toList());
    }

    /** 문구를 검사하기 전에 보낼 수 있는지 먼저 본다. 보낼 수 없는 문구를 AI에 보내지 않는다. */
    @Transactional(readOnly = true)
    public void checkSendable(Order order) {
        requireSendable(posts.findById(order.postId()).orElseThrow(PromotionService::postNotFound), order,
                clock.instant());
    }

    /**
     * 대상을 고르고 알림을 만든다. 모집글 행을 잠가서 동시에 요청해도 한 번만 나간다.
     * 알림은 같은 트랜잭션에서 만든다. 그래야 하루 3개를 정확히 세고, 받은 수와 실제 알림이 어긋나지 않는다.
     *
     * @throws BusinessException POST_NOT_FOUND, NOT_POST_AUTHOR, NOT_CLUB_STAFF, POST_NOT_OPEN, PROMOTION_ALREADY_SENT,
     *                           PROMOTION_AUDIENCE_NOT_ALLOWED, PROMOTION_NO_TARGET
     */
    // 잠근 뒤의 조회가 앞 요청이 커밋한 값을 봐야 해서 READ COMMITTED다. 클럽을 모집글보다 먼저 잠근다 (ClubPostAccess)
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Promotion send(Order order) {
        posts.findClubId(order.postId()).ifPresent(clubs::lock);
        Post post = posts.findByIdForUpdate(order.postId()).orElseThrow(PromotionService::postNotFound);
        Instant now = clock.instant();
        requireSendable(post, order, now);

        List<Long> users = targets.lockUsers(post, order.senderId(), order.audiences(), now);
        Map<Long, List<Long>> clubStaff = order.audiences().contains(PromotionAudience.SIMILAR_CLUBS)
                ? targets.clubStaff(post, order.senderId()) : Map.of();
        if (users.isEmpty() && clubStaff.isEmpty()) {
            throw new BusinessException(ErrorCode.PROMOTION_NO_TARGET);
        }
        List<NotificationMessage> messages = new ArrayList<>();
        users.forEach(userId -> messages.add(NotificationMessage.promotedPost(userId, order.postId(),
                order.message(), order.aiGenerated())));
        clubStaff.forEach((clubId, staff) -> staff.forEach(userId -> messages.add(NotificationMessage.clubPromoted(
                userId, order.postId(), clubId, order.message(), order.aiGenerated()))));
        inbox.saveAll(messages);
        return promotions.saveAndFlush(new Promotion(order.postId(), order.senderId(), order.auto(), order.message(),
                order.aiGenerated(), users.size(), clubStaff.size(), now.truncatedTo(ChronoUnit.SECONDS)));
    }

    private void requireSendable(Post post, Order order, Instant now) {
        requirePromoter(post, order.senderId());
        if (!isOpen(post, now)) {
            throw new BusinessException(ErrorCode.POST_NOT_OPEN);
        }
        if (promotions.existsById(order.postId())) {
            throw new BusinessException(ErrorCode.PROMOTION_ALREADY_SENT);
        }
        if (!allowedAudiences(post).containsAll(order.audiences())) {
            throw new BusinessException(ErrorCode.PROMOTION_AUDIENCE_NOT_ALLOWED);
        }
    }

    /** 홍보 담당은 글 관리자와 다르다. 글을 쓰지 않은 운영진도 홍보할 수 있다 (BR-88). */
    private void requirePromoter(Post post, long userId) {
        if (post.getClubId() == null) {
            if (post.getAuthorId() != userId) {
                throw new BusinessException(ErrorCode.NOT_POST_AUTHOR);
            }
            return;
        }
        if (clubs.roleOf(post.getClubId(), userId).filter(role -> role.isStaffOrLeader()).isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_CLUB_STAFF);
        }
    }

    private static Set<PromotionAudience> allowedAudiences(Post post) {
        return Arrays.stream(PromotionAudience.values()).filter(type -> type.allowedFor(post))
                .collect(Collectors.toCollection(() -> EnumSet.noneOf(PromotionAudience.class)));
    }

    private static boolean isOpen(Post post, Instant now) {
        return post.effectiveState(now).status() == PostStatus.OPEN;
    }

    private static BusinessException postNotFound() {
        return new BusinessException(ErrorCode.POST_NOT_FOUND);
    }
}
