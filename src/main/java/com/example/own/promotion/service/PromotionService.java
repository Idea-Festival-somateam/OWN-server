package com.example.own.promotion.service;

import com.example.own.club.service.ClubPostAccess;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.notification.service.NotificationMessage;
import com.example.own.notification.service.NotificationSender;
import com.example.own.notification.service.PromotionInbox;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostStatus;
import com.example.own.post.repository.PostRepository;
import com.example.own.promotion.domain.Promotion;
import com.example.own.promotion.domain.PromotionAudience;
import com.example.own.promotion.domain.PromotionDraft;
import com.example.own.promotion.domain.PromotionPlan;
import com.example.own.promotion.dto.PromotionResponse;
import com.example.own.promotion.dto.PromotionStatusResponse;
import com.example.own.promotion.repository.PromotionPlanRepository;
import com.example.own.promotion.repository.PromotionRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 홍보 상태, 자동 홍보 설정, 초안 기억, 보내기 (PRD v2 BR-88~93, contracts/api/12-promotion.md). */
@Service
public class PromotionService {

    private final PostRepository posts;
    private final PromotionRepository promotions;
    private final PromotionPlanRepository plans;
    private final PromotionTargets targets;
    private final ClubPostAccess clubs;
    private final PromotionInbox inbox;
    private final NotificationSender notifications;
    private final Clock clock;

    PromotionService(PostRepository posts, PromotionRepository promotions, PromotionPlanRepository plans,
                     PromotionTargets targets, ClubPostAccess clubs, PromotionInbox inbox,
                     NotificationSender notifications, Clock clock) {
        this.plans = plans;
        this.notifications = notifications;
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

        Order withAiGenerated(boolean value) {
            return new Order(postId, senderId, audiences, message, auto, value);
        }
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
        return new PromotionStatusResponse(postId,
                plans.findById(postId).filter(PromotionPlan::isAutoEnabled).isPresent(),
                promotions.findById(postId).map(PromotionResponse::from).orElse(null),
                Arrays.stream(PromotionAudience.values())
                        .map(type -> new PromotionStatusResponse.Audience(type, available.contains(type),
                                counts.getOrDefault(type, 0)))
                        .toList());
    }

    /**
     * 자동 홍보를 켜거나 끈다 (BR-93). 끄는 것은 언제나 된다.
     *
     * @throws BusinessException 켤 때 POST_NOT_OPEN, PROMOTION_ALREADY_SENT. 나머지는 {@link #status}
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void changeAuto(long postId, long userId, boolean enabled) {
        Post post = lock(postId);
        requirePromoter(post, userId);
        if (enabled) {
            requireUnsent(post, clock.instant());
        }
        plan(postId).changeAuto(enabled);
    }

    /**
     * 초안에 쓸 모집글 내용
     *
     * @throws BusinessException POST_NOT_FOUND, NOT_POST_AUTHOR, NOT_CLUB_STAFF, POST_NOT_OPEN, PROMOTION_ALREADY_SENT
     */
    @Transactional(readOnly = true)
    public PromotionFacts draftFacts(long postId, long userId) {
        Post post = posts.findById(postId).orElseThrow(PromotionService::postNotFound);
        requirePromoter(post, userId);
        requireUnsent(post, clock.instant());
        return PromotionFacts.of(post);
    }

    /** AI가 쓰는 동안 바뀐 것이 있을 수 있어서 규칙을 다시 본다. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void rememberDraft(long postId, long userId, PromotionDraft draft) {
        Post post = lock(postId);
        requirePromoter(post, userId);
        requireUnsent(post, clock.instant());
        plan(postId).rememberDraft(draft);
    }

    /** @return 자동 홍보로 보낼 글의 내용. 꺼져 있거나 보낼 수 없는 글이면 비어 있다 */
    @Transactional(readOnly = true)
    public Optional<PromotionFacts> autoFacts(long postId) {
        if (plans.findById(postId).filter(PromotionPlan::isAutoEnabled).isEmpty() || promotions.existsById(postId)) {
            return Optional.empty();
        }
        return posts.findById(postId).filter(post -> isOpen(post, clock.instant())).map(PromotionFacts::of);
    }

    /**
     * 고를 수 있는 대상 전부에게 작성자 이름으로 보내고, 작성자에게 보낸 문구와 받은 수를 알린다 (BR-93).
     *
     * @param written 문구를 쓸 때 본 모집글 내용. 그 사이 일정, 장소, 남은 자리가 바뀌었으면 지금 내용의 정해진 문구로 보낸다
     * @return 문구를 쓰는 동안 자동 홍보를 껐으면 보내지 않고 false
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public boolean sendAuto(long postId, PromotionFacts written, PromotionDraft draft) {
        Post post = lock(postId);
        if (!plan(postId).isAutoEnabled()) {
            return false;
        }
        PromotionFacts now = PromotionFacts.of(post);
        PromotionDraft current = now.equals(written) ? draft : new PromotionDraft(now.template(), false);
        Promotion sent = send(post, new Order(postId, post.getAuthorId(), allowedAudiences(post), current.message(),
                true, current.aiGenerated()));
        notifications.send(NotificationMessage.promotionSent(post.getAuthorId(), postId, sent.getMessage(),
                sent.getUserCount(), sent.getClubCount(), sent.isAiGenerated()));
        return true;
    }

    /**
     * 문구를 검사하기 전에 보낼 수 있는지 먼저 본다. 보낼 수 없는 문구를 AI에 보내지 않는다.
     *
     * @return 문구가 마지막 초안 그대로면 그 초안
     */
    @Transactional(readOnly = true)
    public Optional<PromotionDraft> checkSendable(Order order) {
        requireSendable(posts.findById(order.postId()).orElseThrow(PromotionService::postNotFound), order,
                clock.instant());
        return plans.findById(order.postId()).map(plan -> plan.unchangedDraft(order.message()));
    }

    /**
     * 대상을 고르고 알림을 만든다. 모집글 행을 잠가서 동시에 요청해도 한 번만 나간다.
     * 알림은 같은 트랜잭션에서 만든다. 그래야 하루 3개를 정확히 세고, 받은 수와 실제 알림이 어긋나지 않는다.
     *
     * @throws BusinessException POST_NOT_FOUND, NOT_POST_AUTHOR, NOT_CLUB_STAFF, POST_NOT_OPEN, PROMOTION_ALREADY_SENT,
     *                           PROMOTION_AUDIENCE_NOT_ALLOWED, PROMOTION_NO_TARGET
     */
    // 잠근 뒤의 조회가 앞 요청이 커밋한 값을 봐야 해서 READ COMMITTED다
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Promotion send(Order order) {
        return send(lock(order.postId()), order);
    }

    private Promotion send(Post post, Order order) {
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
        // 자동 홍보는 켤 때 권한을 봤다. 그 뒤에 작성자가 운영진에서 빠져도 켜 둔 홍보는 나간다
        if (!order.auto()) {
            requirePromoter(post, order.senderId());
        }
        requireUnsent(post, now);
        if (!allowedAudiences(post).containsAll(order.audiences())) {
            throw new BusinessException(ErrorCode.PROMOTION_AUDIENCE_NOT_ALLOWED);
        }
    }

    private void requireUnsent(Post post, Instant now) {
        if (!isOpen(post, now)) {
            throw new BusinessException(ErrorCode.POST_NOT_OPEN);
        }
        if (promotions.existsById(post.getId())) {
            throw new BusinessException(ErrorCode.PROMOTION_ALREADY_SENT);
        }
    }

    /** 클럽을 모집글보다 먼저 잠근다 (ClubPostAccess) */
    private Post lock(long postId) {
        posts.findClubId(postId).ifPresent(clubs::lock);
        return posts.findByIdForUpdate(postId).orElseThrow(PromotionService::postNotFound);
    }

    /** 모집글 행을 잠근 뒤에 부른다. 그래서 같은 줄을 두 번 넣지 않는다. */
    private PromotionPlan plan(long postId) {
        return plans.findById(postId).orElseGet(() -> plans.save(new PromotionPlan(postId)));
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
