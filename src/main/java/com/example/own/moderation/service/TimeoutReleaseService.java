package com.example.own.moderation.service;

import com.example.own.club.domain.Club;
import com.example.own.club.domain.ClubMember;
import com.example.own.club.domain.ClubRole;
import com.example.own.club.repository.ClubMemberRepository;
import com.example.own.club.repository.ClubRepository;
import com.example.own.event.EventPayload;
import com.example.own.event.EventPublisher;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.global.page.PageResponse;
import com.example.own.moderation.domain.ModerationStrike;
import com.example.own.moderation.domain.ReleaseRequestStatus;
import com.example.own.moderation.domain.TimeoutReleaseRequest;
import com.example.own.moderation.dto.ReleaseDecisionResponse;
import com.example.own.moderation.dto.ReleaseRequestDetailResponse;
import com.example.own.moderation.dto.ReleaseRequestItemResponse;
import com.example.own.moderation.dto.ReleaseRequestResponse;
import com.example.own.moderation.repository.ModerationStrikeRepository;
import com.example.own.moderation.repository.TimeoutReleaseRequestRepository;
import com.example.own.notification.service.NotificationMessage;
import com.example.own.notification.service.NotificationSender;
import com.example.own.user.domain.User;
import com.example.own.user.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 타임아웃 해제 요청과 클럽장의 결정 (PRD v2 BR-82, BR-83, BR-85). 걸린 글 원문은 요청을 받은 클럽의 지금 클럽장만 본다.
 * 바꾸는 일은 클럽 행, 사용자 행이나 요청 행 순으로 잠근다. 잠근 뒤의 값을 봐야 해서 READ_COMMITTED다.
 */
@Service
public class TimeoutReleaseService {

    private final ClubRepository clubs;
    private final ClubMemberRepository members;
    private final UserRepository users;
    private final ModerationStrikeRepository strikes;
    private final TimeoutReleaseRequestRepository requests;
    private final FlaggedContents contents;
    private final EventPublisher events;
    private final NotificationSender notifications;
    private final Clock clock;

    TimeoutReleaseService(ClubRepository clubs, ClubMemberRepository members, UserRepository users,
                          ModerationStrikeRepository strikes, TimeoutReleaseRequestRepository requests,
                          FlaggedContents contents, EventPublisher events, NotificationSender notifications,
                          Clock clock) {
        this.notifications = notifications;
        this.clubs = clubs;
        this.members = members;
        this.users = users;
        this.strikes = strikes;
        this.requests = requests;
        this.contents = contents;
        this.events = events;
        this.clock = clock;
    }

    /** 타임아웃 한 번에 클럽마다 한 번. '그대로'로 끝났어도 다시 보낼 수 없다. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ReleaseRequestResponse request(long clubId, long userId, String message) {
        Club club = lock(clubId);
        ClubMember member = members.findByClubIdAndUserId(clubId, userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_CLUB_MEMBER));
        if (member.getRole() == ClubRole.LEADER) {
            throw new BusinessException(ErrorCode.CANNOT_TARGET_LEADER);
        }
        // 그 사이에 새 타임아웃을 받으면 새 것에 보낸 요청이 되게 한다
        String nickname = users.findByIdForUpdate(userId).map(User::getNickname).orElse("");
        Instant now = clock.instant();
        ModerationStrike timeout = strikes.findFirstByUserIdOrderByIdDesc(userId)
                .filter(strike -> strike.isTimeoutActive(now))
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_TIMED_OUT));
        if (requests.existsByStrikeIdAndClubId(timeout.getId(), clubId)) {
            throw new BusinessException(ErrorCode.RELEASE_REQUEST_ALREADY_SENT);
        }
        TimeoutReleaseRequest saved = requests.save(new TimeoutReleaseRequest(timeout, clubId, message, now));
        members.findByClubIdAndRole(clubId, ClubRole.LEADER).ifPresent(leader -> notifications.send(
                NotificationMessage.timeoutReleaseRequested(leader.getUserId(), clubId, club.getName(), nickname)));
        return ReleaseRequestResponse.of(saved, now);
    }

    /** 대기 중인 요청을 먼저 보낸 순으로 */
    @Transactional(readOnly = true)
    public PageResponse<ReleaseRequestItemResponse> list(long clubId, long userId, int page, int size) {
        requireClub(clubId);
        requireLeader(clubId, userId);
        Page<TimeoutReleaseRequest> result = requests.findWaiting(clubId, clock.instant(), PageRequest.of(page, size));
        Map<Long, User> byId = users
                .findAllById(result.getContent().stream().map(TimeoutReleaseRequest::getUserId).toList()).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
        List<ReleaseRequestItemResponse> content = result.getContent().stream()
                // 없는 회원이 한 명 있다고 목록 전체가 실패하지 않게 건너뛴다
                .filter(request -> byId.containsKey(request.getUserId()))
                .map(request -> ReleaseRequestItemResponse.of(request, byId.get(request.getUserId())))
                .toList();
        return PageResponse.of(content, page, size, result.getTotalElements());
    }

    /** 걸린 글 원문까지 */
    @Transactional(readOnly = true)
    public ReleaseRequestDetailResponse detail(long clubId, long requestId, long userId) {
        requireClub(clubId);
        requireLeader(clubId, userId);
        TimeoutReleaseRequest request = requests.findByIdAndClubId(requestId, clubId)
                .orElseThrow(TimeoutReleaseService::notFound);
        User requester = users.findById(request.getUserId()).orElseThrow(TimeoutReleaseService::notFound);
        Instant now = clock.instant();
        return ReleaseRequestDetailResponse.of(request, requester, now, contents.of(request.getStrikeId(), now));
    }

    /** @param decision RELEASED(풀기) 또는 KEPT(그대로). 풀어도 걸린 횟수는 그대로다 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ReleaseDecisionResponse decide(long clubId, long requestId, long userId, ReleaseRequestStatus decision) {
        Club club = lock(clubId);
        requireLeader(clubId, userId);
        TimeoutReleaseRequest request = requests.findForUpdate(requestId, clubId)
                .orElseThrow(TimeoutReleaseService::notFound);
        if (request.statusAt(clock.instant()) != ReleaseRequestStatus.PENDING) {
            throw new BusinessException(ErrorCode.RELEASE_REQUEST_NOT_PENDING);
        }
        // 요청한 뒤에 클럽장이 된 사람이 스스로 풀지 못하게 한다
        if (request.getUserId() == userId) {
            throw new BusinessException(ErrorCode.CANNOT_TARGET_LEADER);
        }
        request.decide(decision);
        boolean released = decision == ReleaseRequestStatus.RELEASED;
        if (released) {
            events.publish(new EventPayload.UserTimeoutChanged(request.getUserId()));
        }
        notifications.send(NotificationMessage.timeoutReleaseDecided(request.getUserId(), clubId, club.getName(),
                released));
        return new ReleaseDecisionResponse(requestId, decision);
    }

    private Club lock(long clubId) {
        return clubs.findByIdForUpdate(clubId).orElseThrow(() -> new BusinessException(ErrorCode.CLUB_NOT_FOUND));
    }

    private void requireClub(long clubId) {
        if (!clubs.existsById(clubId)) {
            throw new BusinessException(ErrorCode.CLUB_NOT_FOUND);
        }
    }

    private void requireLeader(long clubId, long userId) {
        members.findByClubIdAndUserId(clubId, userId)
                .filter(member -> member.getRole() == ClubRole.LEADER)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_CLUB_LEADER));
    }

    private static BusinessException notFound() {
        return new BusinessException(ErrorCode.RELEASE_REQUEST_NOT_FOUND);
    }
}
