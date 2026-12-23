package com.example.own.post.service;

import com.example.own.notification.service.NotificationMessage;
import com.example.own.notification.service.NotificationSender;
import com.example.own.post.domain.Post;
import com.example.own.post.repository.PostRepository;
import java.time.Instant;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 모집글 하나의 인원 부족 알림 (PRD v2 BR-86). 글마다 따로 트랜잭션을 열고 모집글 행을 잠근 뒤 다시 확인해서,
 * 작업이 겹치거나 서버를 다시 켜도 한 번만 간다.
 */
@Component
class PostShortageNotifier {

    private final PostRepository posts;
    private final NotificationSender notifications;
    private final ApplicationEventPublisher events;

    PostShortageNotifier(PostRepository posts, NotificationSender notifications, ApplicationEventPublisher events) {
        this.events = events;
        this.posts = posts;
        this.notifications = notifications;
    }

    /** @return 알렸으면 true */
    @Transactional
    public boolean check(long postId, Instant now) {
        Post post = posts.findByIdForUpdate(postId).orElse(null);
        if (post == null || !post.checkShortage(now)) {
            return false;
        }
        notifications.send(NotificationMessage.postShortage(post.getAuthorId(), postId, post.getTitle(),
                post.getDeadlineAt(), post.getConfirmedCount(), post.getCapacity()));
        events.publishEvent(new PostShortageNotified(postId));
        return true;
    }
}
