package com.example.own.club.service;

import com.example.own.club.domain.Club;
import com.example.own.club.domain.ClubJoinRequest;
import com.example.own.club.dto.ClubJoinApproveResponse;
import com.example.own.club.dto.ClubJoinRejectResponse;
import com.example.own.club.dto.ClubJoinRequestItemResponse;
import com.example.own.club.repository.ClubJoinRequestRepository;
import com.example.own.club.repository.ClubRepository;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.global.page.PageResponse;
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
import org.springframework.transaction.annotation.Transactional;

/** 가입 신청 목록, 승인, 거절, 취소 (PRD v2 BR-33, BR-36, BR-38, BR-43). 승인과 거절은 클럽장과 운영진만 한다. */
@Service
public class ClubJoinRequestService {

    private final ClubRepository clubs;
    private final ClubJoinRequestRepository joinRequests;
    private final UserRepository users;
    private final ClubStaffCheck staffCheck;
    private final ClubMemberAdder memberAdder;
    private final NotificationSender notifications;
    private final Clock clock;

    ClubJoinRequestService(ClubRepository clubs, ClubJoinRequestRepository joinRequests, UserRepository users,
                           ClubStaffCheck staffCheck, ClubMemberAdder memberAdder, NotificationSender notifications,
                           Clock clock) {
        this.clubs = clubs;
        this.joinRequests = joinRequests;
        this.users = users;
        this.staffCheck = staffCheck;
        this.memberAdder = memberAdder;
        this.notifications = notifications;
        this.clock = clock;
    }

    /** 대기 중인 신청을 먼저 신청한 순으로. 만료된 신청은 만료 작업이 늦어도 나오지 않는다. */
    @Transactional(readOnly = true)
    public PageResponse<ClubJoinRequestItemResponse> list(long clubId, long userId, int page, int size) {
        if (!clubs.existsById(clubId)) {
            throw new BusinessException(ErrorCode.CLUB_NOT_FOUND);
        }
        staffCheck.require(clubId, userId);
        Page<ClubJoinRequest> result = joinRequests.findWaiting(clubId, clock.instant(), PageRequest.of(page, size));
        Map<Long, User> applicants = users
                .findAllById(result.getContent().stream().map(ClubJoinRequest::getUserId).toList()).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
        List<ClubJoinRequestItemResponse> content = result.getContent().stream()
                // 없는 회원이 한 명 있다고 목록 전체가 실패하지 않게 건너뛴다
                .filter(request -> applicants.containsKey(request.getUserId()))
                .map(request -> ClubJoinRequestItemResponse.of(request, applicants.get(request.getUserId())))
                .toList();
        return PageResponse.of(content, page, size, result.getTotalElements());
    }

    /** 승인. 정원이 차 있으면 CLUB_FULL이고 신청은 대기 중으로 남는다. 동시에 승인해도 정원을 넘지 않는다. */
    @Transactional
    public ClubJoinApproveResponse approve(long clubId, long requestId, long userId) {
        Club club = lock(clubId);
        staffCheck.require(clubId, userId);
        Instant now = clock.instant();
        ClubJoinRequest request = findProcessable(clubId, requestId, now);
        if (club.isFull()) {
            throw new BusinessException(ErrorCode.CLUB_FULL);
        }
        request.approve();
        // 멤버가 될 때 대기 신청도 함께 끝내므로(ClubJoinService), 대기 중인 사람은 아직 멤버가 아니다
        memberAdder.add(club, request.getUserId(), now);
        notifications.send(NotificationMessage.clubJoinApproved(request.getUserId(), clubId, club.getName()));
        return new ClubJoinApproveResponse(requestId, request.getStatus(), club.getMemberCount());
    }

    /** 거절. 거절된 사람도 다시 신청할 수 있다 (BR-38). */
    @Transactional
    public ClubJoinRejectResponse reject(long clubId, long requestId, long userId) {
        Club club = lock(clubId);
        staffCheck.require(clubId, userId);
        ClubJoinRequest request = findProcessable(clubId, requestId, clock.instant());
        request.reject();
        notifications.send(NotificationMessage.clubJoinRejected(request.getUserId(), clubId, club.getName()));
        return new ClubJoinRejectResponse(requestId, request.getStatus());
    }

    /** 내 대기 중인 신청을 취소한다. 그 사이에 처리됐거나 만료됐으면 CLUB_JOIN_REQUEST_NOT_FOUND. */
    @Transactional
    public void cancelMine(long clubId, long userId) {
        lock(clubId);
        Instant now = clock.instant();
        joinRequests.findByClubIdAndPendingUserId(clubId, userId)
                .filter(request -> request.isWaiting(now))
                .orElseThrow(() -> new BusinessException(ErrorCode.CLUB_JOIN_REQUEST_NOT_FOUND))
                .cancel();
    }

    /** 승인, 취소, 만료, 바로 가입이 겹쳐도 하나만 되게 클럽 행을 먼저 잠근다. */
    private Club lock(long clubId) {
        return clubs.findByIdForUpdate(clubId).orElseThrow(() -> new BusinessException(ErrorCode.CLUB_NOT_FOUND));
    }

    private ClubJoinRequest findProcessable(long clubId, long requestId, Instant now) {
        ClubJoinRequest request = joinRequests.findByIdAndClubId(requestId, clubId)
                .orElseThrow(() -> new BusinessException(ErrorCode.CLUB_JOIN_REQUEST_NOT_FOUND));
        if (!request.isWaiting(now)) {
            throw new BusinessException(ErrorCode.CLUB_JOIN_REQUEST_NOT_PENDING);
        }
        return request;
    }
}
