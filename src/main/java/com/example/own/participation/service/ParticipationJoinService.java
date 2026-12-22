package com.example.own.participation.service;

import com.example.own.event.EventPayload;
import com.example.own.event.EventPublisher;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.mypage.domain.ActivityType;
import com.example.own.mypage.service.ActivityRecorder;
import com.example.own.participation.domain.Participation;
import com.example.own.participation.domain.ParticipationStatus;
import com.example.own.participation.dto.ParticipationResponse;
import com.example.own.participation.repository.ParticipationRepository;
import com.example.own.post.domain.JoinApplicant;
import com.example.own.post.domain.JoinBlock;
import com.example.own.post.domain.JoinCheck;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostState;
import com.example.own.post.repository.PostRepository;
import com.example.own.user.domain.User;
import com.example.own.user.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 참가 신청 (FR-JOIN-01, BR-09). 선착순으로 바로 확정한다.
 * 모집글 행을 잠근 뒤 조건을 확인하고 확정해서, 동시에 신청이 몰려도 정원을 넘지 않는다 (BR-09a, PRD 13장).
 * TODO 작성자에게 PARTICIPATION_CONFIRMED 알림, 정원이 차서 닫히면 POST_CLOSED 알림 (알림 만들기 메서드가 생기면 연결한다)
 */
@Service
public class ParticipationJoinService {

    private final PostRepository posts;
    private final UserRepository users;
    private final ParticipationRepository participations;
    private final SportLevels sportLevels;
    private final EventPublisher events;
    private final ActivityRecorder activityRecorder;
    private final Clock clock;

    ParticipationJoinService(PostRepository posts, UserRepository users, ParticipationRepository participations,
                             SportLevels sportLevels, EventPublisher events, ActivityRecorder activityRecorder,
                             Clock clock) {
        this.activityRecorder = activityRecorder;
        this.posts = posts;
        this.users = users;
        this.participations = participations;
        this.sportLevels = sportLevels;
        this.events = events;
        this.clock = clock;
    }

    /** @param userId 인증 토큰에서 꺼낸 신청자 ID */
    @Transactional
    public ParticipationResponse.Result join(long postId, long userId) {
        // 정원 확인과 확정이 다른 신청·취소·정원 변경과 겹치지 않게 모집글 행을 먼저 잠근다
        Post post = posts.findByIdForUpdate(postId)
                .orElseThrow(() -> new BusinessException(ErrorCode.POST_NOT_FOUND));
        User user = users.findById(userId).orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        Instant now = clock.instant();

        // 이미 확정된 사람이 다시 요청하면 200과 기존 참가 정보를 준다 (재시도해도 안전해야 한다).
        // 마지막 자리를 채운 그 신청의 재시도가 '모집 중이 아님'으로 실패하지 않도록 다른 검사보다 먼저 본다.
        Optional<Participation> existing =
                participations.findByPostIdAndUserIdAndStatus(postId, userId, ParticipationStatus.CONFIRMED);
        if (existing.isPresent()) {
            return new ParticipationResponse.Result(response(existing.get(), post, now), false);
        }

        JoinApplicant applicant = new JoinApplicant(userId, user.getGender(), user.getBirthDate(),
                sportLevels.levelOf(userId, post.getSport(), post.getSportOther()).orElse(null));
        Optional<JoinBlock> block = JoinCheck.blockedBy(post, applicant, now);
        if (block.isPresent()) {
            throw new BusinessException(block.get().code(), block.get().details());
        }

        post.confirmParticipant(now);
        Participation saved = participations.saveAndFlush(Participation.confirm(postId, userId, now));
        activityRecorder.record(userId, ActivityType.JOINED, postId, now);
        events.publish(new EventPayload.ParticipationConfirmed(postId, userId));
        return new ParticipationResponse.Result(response(saved, post, now), true);
    }

    private static ParticipationResponse response(Participation participation, Post post, Instant now) {
        PostState state = post.effectiveState(now);
        // chatRoomId는 채팅 테이블을 Nest만 써서 Spring이 알 수 없다 (계약에 전달 방법이 없다)
        return new ParticipationResponse(participation.getId(), participation.getStatus(),
                new ParticipationResponse.PostInfo(post.getId(), state.status(), state.closedReason(),
                        post.getConfirmedCount(), post.getCapacity()),
                null);
    }
}
