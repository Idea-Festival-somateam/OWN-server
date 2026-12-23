package com.example.own.moderation.service;

import com.example.own.event.EventPayload;
import com.example.own.event.EventPublisher;
import com.example.own.moderation.domain.FlaggedContent;
import com.example.own.moderation.domain.FlaggedSource;
import com.example.own.moderation.domain.ModeratedMessage;
import com.example.own.moderation.domain.ModerationCategory;
import com.example.own.moderation.domain.ModerationStrike;
import com.example.own.moderation.repository.FlaggedContentRepository;
import com.example.own.moderation.repository.ModeratedMessageRepository;
import com.example.own.moderation.repository.ModerationStrikeRepository;
import com.example.own.moderation.repository.TimeoutReleaseRequestRepository;
import com.example.own.notification.service.NotificationMessage;
import com.example.own.notification.service.NotificationSender;
import com.example.own.user.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 검사 결과를 저장하고 걸린 횟수를 올린다 (PRD v2 BR-79, BR-85). 댓글과 단체 채팅을 합쳐서 센다.
 * 사용자 행을 번호 순으로 먼저 잠근다. 그래서 동시에 걸리거나 같은 메시지가 두 번 와도 한 번씩만 센다.
 * 앞 요청이 커밋한 것을 잠근 뒤에 봐야 해서 READ_COMMITTED다.
 */
@Service
public class StrikeRecorder {

    private final UserRepository users;
    private final ModerationStrikeRepository strikes;
    private final FlaggedContentRepository contents;
    private final ModeratedMessageRepository messages;
    private final TimeoutReleaseRequestRepository releaseRequests;
    private final EventPublisher events;
    private final NotificationSender notifications;
    private final Clock clock;

    StrikeRecorder(UserRepository users, ModerationStrikeRepository strikes, FlaggedContentRepository contents,
                   ModeratedMessageRepository messages, TimeoutReleaseRequestRepository releaseRequests,
                   EventPublisher events, NotificationSender notifications, Clock clock) {
        this.notifications = notifications;
        this.users = users;
        this.strikes = strikes;
        this.contents = contents;
        this.messages = messages;
        this.releaseRequests = releaseRequests;
        this.events = events;
        this.clock = clock;
    }

    /** 검사한 채팅 메시지 하나 */
    record CheckedMessage(long messageId, long userId, String content, Instant createdAt,
                          List<ModerationCategory> categories) {

        boolean flagged() {
            return !categories.isEmpty();
        }
    }

    /**
     * 걸린 참가자 댓글. 댓글 저장은 CONTENT_FLAGGED로 실패하므로, 함께 되돌려지지 않게 그 트랜잭션 밖에서 부른다.
     *
     * <p>마지막으로 횟수가 오른 시각보다 먼저 보낸 댓글은 세지 않는다 (채팅과 같은 규칙, contracts/api/11-moderation.md).
     * 버튼을 두 번 누르거나 앱이 같은 요청을 다시 보내도 경고와 타임아웃을 한꺼번에 받지 않는다.
     *
     * @param requestedAt 댓글 저장 요청을 받은 시각
     * @param categories  걸린 항목. 하나 이상
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void recordComment(long userId, String comment, Instant requestedAt, List<ModerationCategory> categories) {
        if (users.findByIdForUpdate(userId).isEmpty()) {
            return;
        }
        ModerationStrike last = last(userId);
        if (last != null && requestedAt.isBefore(last.getFlaggedAt())) {
            return;
        }
        ModerationStrike strike = strike(userId, last, clock.instant(), FlaggedSource.COMMENT, categories);
        contents.save(new FlaggedContent(strike, FlaggedSource.COMMENT, comment, categories));
    }

    /**
     * 채팅 검사 한 번의 결과를 저장한다. 같은 사람의 메시지가 여러 개 걸려도 한 번으로 센다.
     *
     * @return 메시지마다 걸린 항목. 그 사이에 이미 저장된 메시지는 처음 결과를 준다
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Map<Long, List<ModerationCategory>> recordMessages(List<CheckedMessage> checked) {
        new TreeSet<>(checked.stream().map(CheckedMessage::userId).toList()).forEach(users::findByIdForUpdate);
        Map<Long, List<ModerationCategory>> results = messages
                .findAllById(checked.stream().map(CheckedMessage::messageId).toList()).stream()
                .collect(Collectors.toMap(ModeratedMessage::getId, ModeratedMessage::getCategories));
        List<CheckedMessage> fresh = checked.stream()
                .filter(message -> !results.containsKey(message.messageId()))
                .toList();
        Instant now = clock.instant();
        for (CheckedMessage message : fresh) {
            messages.save(new ModeratedMessage(message.messageId(), message.categories(), now));
            results.put(message.messageId(), message.categories());
        }
        fresh.stream().filter(CheckedMessage::flagged)
                .collect(Collectors.groupingBy(CheckedMessage::userId, LinkedHashMap::new, Collectors.toList()))
                .forEach((userId, flagged) -> recordFlagged(userId, flagged, now));
        return results;
    }

    /** 마지막으로 횟수가 오른 시각보다 먼저 보낸 메시지는 가리기만 하고 세지 않는다 (BR-79). 원문도 남기지 않는다. */
    private void recordFlagged(long userId, List<CheckedMessage> flagged, Instant now) {
        if (!users.existsById(userId)) {
            return;
        }
        ModerationStrike last = last(userId);
        List<CheckedMessage> counted = flagged.stream()
                .filter(message -> last == null || !message.createdAt().isBefore(last.getFlaggedAt()))
                .toList();
        if (counted.isEmpty()) {
            return;
        }
        ModerationStrike strike = strike(userId, last, now, FlaggedSource.GROUP_CHAT,
                counted.stream().flatMap(message -> message.categories().stream()).toList());
        counted.forEach(message -> contents.save(new FlaggedContent(strike, FlaggedSource.GROUP_CHAT,
                message.content(), message.categories())));
    }

    private ModerationStrike last(long userId) {
        return strikes.findFirstByUserIdOrderByIdDesc(userId).orElse(null);
    }

    /** 횟수를 하나 올리고 본인에게 알린다. 알림에는 걸린 항목만 넣고 원문은 넣지 않는다 (BR-85, BR-108). */
    private ModerationStrike strike(long userId, ModerationStrike last, Instant now, FlaggedSource source,
                                    List<ModerationCategory> categories) {
        Set<ModerationCategory> flagged = EnumSet.copyOf(categories);
        ModerationStrike strike = strikes.save(ModerationStrike.next(userId, last, now));
        if (strike.getTimeoutUntil() == null) {
            notifications.send(NotificationMessage.moderationWarned(userId, source, flagged));
        } else {
            releaseRequests.expireAllOfUser(userId);
            events.publish(new EventPayload.UserTimeoutChanged(userId));
            notifications.send(NotificationMessage.userTimedOut(userId, source, flagged, strike.getTimeoutUntil()));
        }
        return strike;
    }
}
