package com.example.own.club.service;

import com.example.own.club.domain.Club;
import com.example.own.club.domain.ClubJoinRequest;
import com.example.own.club.domain.ClubJoinType;
import com.example.own.club.domain.ClubMember;
import com.example.own.club.dto.ClubJoinResponse;
import com.example.own.club.repository.ClubJoinRequestRepository;
import com.example.own.club.repository.ClubKickedMemberRepository;
import com.example.own.club.repository.ClubMemberRepository;
import com.example.own.club.repository.ClubRepository;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.notification.service.NotificationMessage;
import com.example.own.notification.service.NotificationSender;
import com.example.own.user.domain.User;
import com.example.own.user.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 클럽 가입과 가입 신청 (PRD v2 BR-33, BR-36~39). 클럽의 지금 가입 방식에 따라 바로 멤버가 되거나 신청이 만들어진다.
 * 차단 관계는 보지 않는다. 차단한 사람과도 같은 클럽에 있을 수 있다 (BR-39).
 */
@Service
public class ClubJoinService {

    private final ClubRepository clubs;
    private final ClubMemberRepository members;
    private final ClubJoinRequestRepository joinRequests;
    private final ClubKickedMemberRepository kickedMembers;
    private final UserRepository users;
    private final ClubMemberAdder memberAdder;
    private final NotificationSender notifications;
    private final Clock clock;

    ClubJoinService(ClubRepository clubs, ClubMemberRepository members, ClubJoinRequestRepository joinRequests,
                    ClubKickedMemberRepository kickedMembers,
                    UserRepository users, ClubMemberAdder memberAdder, NotificationSender notifications, Clock clock) {
        this.clubs = clubs;
        this.members = members;
        this.joinRequests = joinRequests;
        this.kickedMembers = kickedMembers;
        this.users = users;
        this.memberAdder = memberAdder;
        this.notifications = notifications;
        this.clock = clock;
    }

    /** @param userId 인증 토큰에서 꺼낸 사용자 ID */
    @Transactional
    public ClubJoinResponse.Outcome join(long clubId, long userId) {
        // 동시에 가입해도 정원을 넘지 않고 신청이 둘 생기지 않게 클럽 행을 먼저 잠근다 (BR-33)
        Club club = clubs.findByIdForUpdate(clubId)
                .orElseThrow(() -> new BusinessException(ErrorCode.CLUB_NOT_FOUND));
        User applicant = users.findById(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        // 이미 멤버면 재시도로 보고 지금 상태를 준다. 마지막 자리를 채운 가입의 재시도가 CLUB_FULL이 되지 않게 먼저 본다.
        Optional<ClubMember> member = members.findByClubIdAndUserId(clubId, userId);
        if (member.isPresent()) {
            return new ClubJoinResponse.Outcome(ClubJoinResponse.joined(clubId, member.get().getRole()), false);
        }
        if (kickedMembers.existsByClubIdAndUserId(clubId, userId)) {
            throw new BusinessException(ErrorCode.CLUB_KICKED);
        }

        Instant now = clock.instant();
        ClubJoinRequest waiting = findWaiting(clubId, userId, now);
        if (club.getJoinType() == ClubJoinType.INSTANT) {
            if (club.isFull()) {
                throw new BusinessException(ErrorCode.CLUB_FULL);
            }
            // '승인 후 가입'일 때 한 신청이 남아 있으면 같이 끝낸다 (BR-36). 본인이 들어온 것이라 승인 알림은 보내지 않는다.
            if (waiting != null) {
                waiting.approve();
            }
            ClubMember joined = memberAdder.add(club, userId, now);
            return new ClubJoinResponse.Outcome(ClubJoinResponse.joined(clubId, joined.getRole()), true);
        }
        // 정원이 차도 신청은 받는다. 승인할 때 정원을 본다 (BR-33).
        if (waiting != null) {
            return new ClubJoinResponse.Outcome(ClubJoinResponse.requested(waiting), false);
        }
        ClubJoinRequest created = joinRequests.save(ClubJoinRequest.create(clubId, userId, now));
        members.findStaffIds(List.of(clubId)).forEach(staffId -> notifications.send(
                NotificationMessage.clubJoinRequested(staffId, clubId, club.getName(), applicant.getNickname())));
        return new ClubJoinResponse.Outcome(ClubJoinResponse.requested(created), true);
    }

    /** 내 대기 중인 신청. 기한이 지났는데 만료 작업이 아직 못 본 신청은 여기서 만료시키고 null을 준다. */
    private ClubJoinRequest findWaiting(long clubId, long userId, Instant now) {
        ClubJoinRequest pending = joinRequests.findByClubIdAndPendingUserId(clubId, userId).orElse(null);
        if (pending == null || pending.isWaiting(now)) {
            return pending;
        }
        pending.expire();
        // 새 신청을 넣기 전에 먼저 반영한다. 순서가 바뀌면 대기 신청 유니크 제약에 걸린다.
        joinRequests.flush();
        return null;
    }
}
