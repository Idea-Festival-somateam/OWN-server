package com.example.own.mypage.service;

import com.example.own.mypage.domain.Activity;
import com.example.own.mypage.domain.ActivityType;
import com.example.own.mypage.repository.ActivityRepository;
import com.example.own.participation.domain.Participation;
import com.example.own.participation.domain.ParticipationStatus;
import com.example.own.participation.repository.ParticipationRepository;
import com.example.own.post.domain.Post;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * 활동 내역 쌓기 (FR-MY-03). 모집글·참가 서비스가 상태를 바꾸는 그 트랜잭션 안에서 부른다.
 * 그래서 상태가 롤백되면 내역도 같이 사라지고, 커밋되면 반드시 남는다.
 */
@Component
public class ActivityRecorder {

    private final ActivityRepository activities;
    private final ParticipationRepository participations;

    ActivityRecorder(ActivityRepository activities, ParticipationRepository participations) {
        this.activities = activities;
        this.participations = participations;
    }

    public void record(long userId, ActivityType type, long postId, Instant occurredAt) {
        activities.save(new Activity(userId, type, postId, occurredAt));
    }

    /** 모임이 끝났다. 작성자와 확정 참가자 모두의 내역에 남는다. 끝난 시각은 모임 종료 시각이다. */
    public void recordEnded(Post post) {
        Set<Long> users = new LinkedHashSet<>();
        users.add(post.getAuthorId());
        for (Participation participation
                : participations.findByPostIdAndStatusOrderByIdAsc(post.getId(), ParticipationStatus.CONFIRMED)) {
            users.add(participation.getUserId());
        }
        for (long userId : users) {
            record(userId, ActivityType.ENDED, post.getId(), post.getEndAt());
        }
    }

    /** 삭제된 모집글의 내역은 남기지 않는다 (PRD FR-MY-03) */
    public void forgetPost(long postId) {
        activities.deleteByPostId(postId);
    }
}
