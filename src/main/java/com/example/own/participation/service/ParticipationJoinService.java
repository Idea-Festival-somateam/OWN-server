package com.example.own.participation.service;

import com.example.own.user.domain.Level;
import com.example.own.grade.service.OwnLevels;
import com.example.own.attendance.service.AttendanceRates;
import com.example.own.attendance.service.AttendanceRecords;
import com.example.own.block.service.BlockQuery;
import com.example.own.club.domain.ClubRole;
import com.example.own.event.EventPayload;
import com.example.own.event.EventPublisher;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.mypage.domain.ActivityType;
import com.example.own.mypage.service.ActivityRecorder;
import com.example.own.notification.service.NotificationMessage;
import com.example.own.notification.service.NotificationSender;
import com.example.own.participation.domain.Participation;
import com.example.own.participation.domain.ParticipationStatus;
import com.example.own.participation.dto.ParticipationResponse;
import com.example.own.participation.repository.ParticipationRepository;
import com.example.own.post.domain.ClosedReason;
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
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import com.example.own.club.service.ClubPostAccess;

/**
 * 참가 신청 (FR-JOIN-01, BR-09).
 * 선착순으로 바로 확정한다.
 * 모집글 행을 잠근 뒤 조건을 확인하고 확정해서,
 * 동시에 신청이 몰려도 정원을 넘지 않는다 (BR-09a, PRD 13장).
 *
 * 작성자에게 참가 확정 및 모집 마감 알림을 보낸다 (BR-26).
 */
@Service
public class ParticipationJoinService {

    private final OwnLevels ownLevels;
    private final PostRepository posts;
    private final UserRepository users;
    private final ParticipationRepository participations;
    private final SportLevels sportLevels;
    private final BlockQuery blockQuery;
    private final EventPublisher events;
    private final ActivityRecorder activityRecorder;
    private final NotificationSender notificationSender;
    private final Clock clock;
    private final ClubPostAccess clubAccess;
    private final AttendanceRecords attendanceRecords;
    private final AttendanceRates attendanceRates;

    ParticipationJoinService(
            PostRepository posts,
            UserRepository users,
            ParticipationRepository participations,
            SportLevels sportLevels,
            BlockQuery blockQuery,
            EventPublisher events,
            ActivityRecorder activityRecorder,
            NotificationSender notificationSender,
            Clock clock,
            ClubPostAccess clubAccess,
            AttendanceRecords attendanceRecords,
            AttendanceRates attendanceRates,
            OwnLevels ownLevels) {
        this.ownLevels = ownLevels;
        this.attendanceRecords = attendanceRecords;
        this.attendanceRates = attendanceRates;
        this.clubAccess = clubAccess;
        this.posts = posts;
        this.users = users;
        this.participations = participations;
        this.sportLevels = sportLevels;
        this.blockQuery = blockQuery;
        this.events = events;
        this.activityRecorder = activityRecorder;
        this.notificationSender = notificationSender;
        this.clock = clock;
    }

    /**
     * @param userId 인증 토큰에서 꺼낸 신청자 ID
     */
    // 클럽 모집글은 글보다 클럽을 먼저 잠가야 해서 잠그기 전에 조회가 하나 있다.
    // READ COMMITTED여야 잠근 뒤의 조회가 그때의 값을 본다.
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ParticipationResponse.Result join(long postId, long userId) {
        // 클럽 모집글은 강퇴·해체와 겹치지 않게 클럽 행을 먼저 잠근다.
        posts.findClubId(postId).ifPresent(clubAccess::lock);

        // 정원 확인과 확정이 다른 신청·취소·정원 변경과 겹치지 않게 모집글 행을 먼저 잠근다.
        Post post = posts.findByIdForUpdate(postId)
                .orElseThrow(() -> new BusinessException(ErrorCode.POST_NOT_FOUND));

        User user = users.findById(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));

        Instant now = clock.instant();

        // 이미 확정된 사람이 다시 요청하면 200과 기존 참가 정보를 준다.
        // 마지막 자리를 채운 그 신청의 재시도가 '모집 중이 아님'으로 실패하지 않도록
        // 다른 검사보다 먼저 본다.
        // 재요청에서는 활동 내역과 알림을 중복 기록하지 않는다.
        Optional<Participation> existing =
                participations.findByPostIdAndUserIdAndStatus(
                        postId, userId, ParticipationStatus.CONFIRMED);

        if (existing.isPresent()) {
            return new ParticipationResponse.Result(
                    response(existing.get(), post, now), false);
        }

        ClubPostAccess.Standing standing = clubAccess.standingOf(userId);
        Level selfLevel = sportLevels.levelOf(userId, post.getSport(), post.getSportOther()).orElse(null);
        JoinApplicant applicant = new JoinApplicant(
                userId,
                user.getGender(),
                user.getBirthDate(),
                selfLevel,
                ownLevels.of(userId, post.getSport(), selfLevel),
                attendanceRates.of(userId).rate(),
                blockQuery.isBlockedBetween(userId, post.getAuthorId()),
                standing.membersOnlyClubIds(), standing.kickedClubIds());

        Optional<JoinBlock> block = JoinCheck.blockedBy(post, applicant, now);

        if (block.isPresent()) {
            throw new BusinessException(block.get().code(), block.get().details());
        }

        // 참가 확정
        post.confirmParticipant(now);

        Participation saved = participations.saveAndFlush(
                Participation.confirm(postId, userId, now));

        // 클럽장이 참가하면 출석은 클럽장이 기록한다
        if (post.getClubId() != null
                && clubAccess.roleOf(post.getClubId(), userId).filter(role -> role == ClubRole.LEADER).isPresent()) {
            attendanceRecords.leaderJoined(postId);
        }

        // 마이페이지 활동 내역 기록 (FR-MY-03)
        activityRecorder.record(userId, ActivityType.JOINED, postId, now);

        events.publish(new EventPayload.ParticipationConfirmed(postId, userId));

        // 참가 확정 알림 → 모집글 작성자
        // NotificationSender가 본 작업의 커밋 이후 알림을 생성한다.
        notificationSender.send(
                NotificationMessage.participationConfirmed(
                        post.getAuthorId(),
                        post.getId(),
                        post.getTitle(),
                        user.getNickname()
                )
        );

        // 정원이 다 차서 모집이 마감되면 작성자에게 알림
        if (post.getConfirmedCount() == post.getCapacity()) {
            notificationSender.send(
                    NotificationMessage.postClosed(
                            post.getAuthorId(),
                            post.getId(),
                            post.getTitle(),
                            ClosedReason.CAPACITY
                    )
            );
        }

        return new ParticipationResponse.Result(
                response(saved, post, now), true);
    }

    private static ParticipationResponse response(
            Participation participation, Post post, Instant now) {

        PostState state = post.effectiveState(now);

        // chatRoomId는 채팅 테이블을 Nest만 써서 Spring이 알 수 없다.
        return new ParticipationResponse(
                participation.getId(),
                participation.getStatus(),
                new ParticipationResponse.PostInfo(
                        post.getId(),
                        state.status(),
                        state.closedReason(),
                        post.getConfirmedCount(),
                        post.getCapacity()),
                null);
    }
}
