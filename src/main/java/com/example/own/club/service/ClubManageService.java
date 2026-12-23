package com.example.own.club.service;

import com.example.own.attendance.service.AttendanceRecords;
import com.example.own.club.domain.Club;
import com.example.own.club.domain.ClubKickedMember;
import com.example.own.club.domain.ClubMember;
import com.example.own.club.domain.ClubRole;
import com.example.own.club.dto.ClubDetailResponse;
import com.example.own.club.dto.ClubRoleResponse;
import com.example.own.club.repository.ClubJoinRequestRepository;
import com.example.own.club.repository.ClubKickedMemberRepository;
import com.example.own.club.repository.ClubMemberRepository;
import com.example.own.club.repository.ClubRepository;
import com.example.own.event.EventPayload;
import com.example.own.event.EventPayload.LeaveReason;
import com.example.own.event.EventPublisher;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import java.time.Clock;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import com.example.own.participation.service.ClubKickParticipationCanceller;
import com.example.own.moderation.repository.TimeoutReleaseRequestRepository;
import com.example.own.notification.service.NotificationMessage;
import com.example.own.notification.service.NotificationSender;
import com.example.own.post.repository.PostRepository;

/**
 * 강퇴와 풀기, 운영진 지정·해제, 클럽장 넘기기, 해체 (PRD v2 BR-40, BR-43~47).
 * 모두 클럽 행을 가장 먼저 잠근다. 그래서 인원이 어긋나거나 클럽장이 둘이 되지 않고, 권한은 잠근 뒤의 지금 역할로 본다.
 */
@Service
public class ClubManageService {

    private final ClubRepository clubs;
    private final ClubMemberRepository members;
    private final ClubKickedMemberRepository kickedMembers;
    private final ClubJoinRequestRepository joinRequests;
    private final ClubStaffCheck staffCheck;
    private final ClubDetailAssembler assembler;
    private final EventPublisher events;
    private final Clock clock;
    private final PostRepository posts;
    private final ClubKickParticipationCanceller participationCanceller;
    private final AttendanceRecords attendanceRecords;
    private final ClubAllianceSync allianceSync;
    private final TimeoutReleaseRequestRepository releaseRequests;
    private final NotificationSender notifications;

    ClubManageService(ClubRepository clubs, ClubMemberRepository members, ClubKickedMemberRepository kickedMembers,
                      ClubJoinRequestRepository joinRequests, ClubStaffCheck staffCheck,
                      ClubDetailAssembler assembler, EventPublisher events, Clock clock,
                      PostRepository posts, ClubKickParticipationCanceller participationCanceller,
                      AttendanceRecords attendanceRecords, ClubAllianceSync allianceSync,
                      TimeoutReleaseRequestRepository releaseRequests, NotificationSender notifications) {
        this.notifications = notifications;
        this.releaseRequests = releaseRequests;
        this.allianceSync = allianceSync;
        this.attendanceRecords = attendanceRecords;
        this.posts = posts;
        this.participationCanceller = participationCanceller;
        this.clubs = clubs;
        this.members = members;
        this.kickedMembers = kickedMembers;
        this.joinRequests = joinRequests;
        this.staffCheck = staffCheck;
        this.assembler = assembler;
        this.events = events;
        this.clock = clock;
    }

    /** 운영진은 일반 멤버만, 클럽장은 운영진과 멤버를 내보낸다. 시작 전 클럽 모임의 참가도 취소한다 (BR-46). */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void kick(long clubId, long actorId, long targetId) {
        Club club = lock(clubId);
        staffCheck.require(clubId, actorId);
        ClubMember target = findTarget(clubId, targetId);
        if (target.getRole() == ClubRole.STAFF) {
            requireLeader(clubId, actorId);
        }
        members.delete(target);
        club.removeMember();
        releaseRequests.expireOfMember(clubId, targetId);
        Instant now = clock.instant();
        kickedMembers.save(new ClubKickedMember(clubId, targetId, now));
        int cancelledPosts = participationCanceller.cancel(clubId, targetId, now);
        events.publish(new EventPayload.ClubLeft(clubId, targetId, LeaveReason.KICKED));
        allianceSync.roleChanged(clubId, targetId, target.getRole(), null);
        notifications.send(NotificationMessage.clubKicked(targetId, clubId, club.getName(), cancelledPosts));
    }

    /** 풀어 줘도 바로 멤버가 되지는 않는다. 목록에 없는 사람이어도 성공이다. */
    @Transactional
    public void unkick(long clubId, long actorId, long targetId) {
        lock(clubId);
        staffCheck.require(clubId, actorId);
        kickedMembers.deleteByClubIdAndUserId(clubId, targetId);
    }

    /** @param role STAFF(지정) 또는 MEMBER(해제). 이미 그 역할이면 그대로 성공이다. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ClubRoleResponse changeStaff(long clubId, long actorId, long targetId, ClubRole role) {
        Club club = lock(clubId);
        requireLeader(clubId, actorId);
        ClubMember target = findTarget(clubId, targetId);
        ClubRole before = target.getRole();
        target.changeRole(role);
        allianceSync.roleChanged(clubId, targetId, before, role);
        if (before != role) {
            notifications.send(NotificationMessage.clubRoleChanged(targetId, clubId, club.getName(), role));
        }
        return new ClubRoleResponse(targetId, role);
    }

    /** 원래 클럽장은 일반 멤버가 된다 (BR-45). */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ClubDetailResponse handOver(long clubId, long actorId, long targetId) {
        Club club = lock(clubId);
        ClubMember leader = requireLeader(clubId, actorId);
        ClubMember target = findTarget(clubId, targetId);
        ClubRole before = target.getRole();
        leader.changeRole(ClubRole.MEMBER);
        target.changeRole(ClubRole.LEADER);
        allianceSync.roleChanged(clubId, actorId, ClubRole.LEADER, ClubRole.MEMBER);
        allianceSync.roleChanged(clubId, targetId, before, ClubRole.LEADER);
        notifications.send(NotificationMessage.clubRoleChanged(targetId, clubId, club.getName(), ClubRole.LEADER));
        return assembler.assemble(club, actorId);
    }

    /**
     * 해체. 멤버, 가입 신청, 강퇴 목록까지 지워서 같은 이름을 다시 쓸 수 있다.
     * 끝나지 않은 클럽 모집글이 있거나, 끝난 모임의 출석 기록·평가 기한이 남았으면 막는다 (BR-47).
     * 맺고 있던 연합도 모두 풀린다.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void disband(long clubId, long actorId) {
        Club club = lock(clubId);
        requireLeader(clubId, actorId);
        Instant now = clock.instant();
        if (posts.existsActiveOfClub(clubId, now)) {
            throw new BusinessException(ErrorCode.CLUB_HAS_ACTIVE_POSTS);
        }
        if (attendanceRecords.existOpenOfClub(clubId, now)) {
            throw new BusinessException(ErrorCode.CLUB_HAS_OPEN_RECORDS);
        }
        allianceSync.disbanded(club);
        joinRequests.deleteAllOfClub(clubId);
        releaseRequests.deleteAllOfClub(clubId);
        kickedMembers.deleteAllOfClub(clubId);
        members.deleteAllOfClub(clubId);
        clubs.delete(club);
        events.publish(new EventPayload.ClubDisbanded(clubId));
    }

    private Club lock(long clubId) {
        return clubs.findByIdForUpdate(clubId).orElseThrow(() -> new BusinessException(ErrorCode.CLUB_NOT_FOUND));
    }

    private ClubMember requireLeader(long clubId, long userId) {
        return members.findByClubIdAndUserId(clubId, userId)
                .filter(member -> member.getRole() == ClubRole.LEADER)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_CLUB_LEADER));
    }

    /** 클럽장이 아닌 멤버. 클럽장을 대상으로 하는 동작(자기 자신에게 넘기기 포함)은 막는다. */
    private ClubMember findTarget(long clubId, long userId) {
        ClubMember target = members.findByClubIdAndUserId(clubId, userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.CLUB_MEMBER_NOT_FOUND));
        if (target.getRole() == ClubRole.LEADER) {
            throw new BusinessException(ErrorCode.CANNOT_TARGET_LEADER);
        }
        return target;
    }
}
