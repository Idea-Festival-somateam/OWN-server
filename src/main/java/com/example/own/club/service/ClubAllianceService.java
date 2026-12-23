package com.example.own.club.service;

import com.example.own.club.domain.AllianceRequestStatus;
import com.example.own.club.domain.Club;
import com.example.own.club.domain.ClubAlliance;
import com.example.own.club.domain.ClubAllianceRequest;
import com.example.own.club.domain.ClubMember;
import com.example.own.club.domain.ClubRole;
import com.example.own.club.dto.AllianceDecisionResponse;
import com.example.own.club.dto.AllianceRequestDirection;
import com.example.own.club.dto.AllianceRequestResponse;
import com.example.own.club.dto.AllianceResponse;
import com.example.own.club.repository.ClubAllianceRepository;
import com.example.own.club.repository.ClubAllianceRequestRepository;
import com.example.own.club.repository.ClubMemberRepository;
import com.example.own.club.repository.ClubRepository;
import com.example.own.event.EventPayload;
import com.example.own.event.EventPublisher;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.global.page.PageResponse;
import com.example.own.notification.service.NotificationMessage;
import com.example.own.notification.service.NotificationSender;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 클럽 연합의 요청, 수락, 거절, 풀기, 목록 (PRD v2 BR-50~53). 목록 말고는 클럽장만 한다.
 *
 * <p>두 클럽이 함께 바뀌는 일은 두 클럽 행을 번호가 작은 것부터 잠그고 한다. 그래서 서로 동시에 요청하거나
 * 수락해도 대기 중인 요청과 연합이 하나씩만 생긴다. 잠그기 전에 조회가 하나 있을 수 있어서 READ COMMITTED로 한다.
 */
@Service
public class ClubAllianceService {

    private final ClubRepository clubs;
    private final ClubMemberRepository members;
    private final ClubAllianceRepository alliances;
    private final ClubAllianceRequestRepository requests;
    private final EventPublisher events;
    private final NotificationSender notifications;
    private final Clock clock;

    ClubAllianceService(ClubRepository clubs, ClubMemberRepository members, ClubAllianceRepository alliances,
                        ClubAllianceRequestRepository requests, EventPublisher events,
                        NotificationSender notifications, Clock clock) {
        this.clubs = clubs;
        this.members = members;
        this.alliances = alliances;
        this.requests = requests;
        this.events = events;
        this.notifications = notifications;
        this.clock = clock;
    }

    /** 연합 클럽 목록. 누구나 본다. */
    @Transactional(readOnly = true)
    public PageResponse<AllianceResponse> list(long clubId, int page, int size) {
        requireClub(clubId);
        Page<ClubAlliance> found = alliances.findOfClub(clubId, PageRequest.of(page, size));
        Map<Long, Club> partners = clubsById(found.stream().map(alliance -> alliance.partnerOf(clubId)).toList());
        List<AllianceResponse> content = found.stream()
                .filter(alliance -> partners.containsKey(alliance.partnerOf(clubId)))
                .map(alliance -> AllianceResponse.of(alliance, partners.get(alliance.partnerOf(clubId))))
                .toList();
        return PageResponse.of(content, page, size, found.getTotalElements());
    }

    /** 받은 요청은 대기 중인 것만, 보낸 요청은 처리된 것까지 준다. */
    @Transactional(readOnly = true)
    public PageResponse<AllianceRequestResponse> requests(long clubId, long userId, AllianceRequestDirection direction,
                                                          int page, int size) {
        requireClub(clubId);
        requireLeader(clubId, userId);
        Instant now = clock.instant();
        PageRequest pageable = PageRequest.of(page, size);
        Page<ClubAllianceRequest> found = direction == AllianceRequestDirection.SENT
                ? requests.findByFromClubIdOrderByCreatedAtDescIdDesc(clubId, pageable)
                : requests.findWaiting(clubId, now, pageable);
        Map<Long, Club> partners = clubsById(found.stream().map(request -> request.partnerOf(clubId)).toList());
        List<AllianceRequestResponse> content = found.stream()
                .filter(request -> partners.containsKey(request.partnerOf(clubId)))
                .map(request -> AllianceRequestResponse.of(request, partners.get(request.partnerOf(clubId)), now))
                .toList();
        return PageResponse.of(content, page, size, found.getTotalElements());
    }

    /** 상대 클럽장에게 연합을 요청한다. 거절되거나 만료된 뒤에는 다시 요청할 수 있다. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AllianceRequestResponse request(long clubId, long userId, long targetClubId) {
        Map<Long, Club> locked = lockInOrder(clubId, targetClubId);
        Club club = find(locked, clubId);
        requireLeader(clubId, userId);
        if (clubId == targetClubId) {
            throw new BusinessException(ErrorCode.CANNOT_ALLY_SELF);
        }
        Club target = find(locked, targetClubId);
        if (alliances.existsByClubAIdAndClubBId(Math.min(clubId, targetClubId), Math.max(clubId, targetClubId))) {
            throw new BusinessException(ErrorCode.ALREADY_ALLIED);
        }
        Instant now = clock.instant();
        requests.findByPendingPair(ClubAllianceRequest.pairOf(clubId, targetClubId)).ifPresent(previous -> {
            if (previous.statusAt(now) == AllianceRequestStatus.PENDING) {
                throw new BusinessException(ErrorCode.ALLIANCE_REQUEST_ALREADY_PENDING);
            }
            previous.expire();
            // 새 요청을 넣기 전에 유니크 칸을 비운다
            requests.flush();
        });
        ClubAllianceRequest saved = requests.save(ClubAllianceRequest.create(clubId, targetClubId, now));
        leaderOf(targetClubId).ifPresent(leaderId -> notifications.send(
                NotificationMessage.allianceRequested(leaderId, targetClubId, club.getName())));
        return AllianceRequestResponse.of(saved, target, now);
    }

    /** 수락하면 바로 연합이 되고, 두 클럽의 클럽장과 운영진이 들어가는 채팅방이 생긴다 (BR-52). */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AllianceDecisionResponse accept(long clubId, long requestId, long userId) {
        ClubAllianceRequest request = lockReceived(clubId, requestId, userId);
        long partnerId = request.getFromClubId();
        request.accept();
        ClubAlliance alliance = alliances.save(ClubAlliance.between(clubId, partnerId, clock.instant()));
        List<Long> clubIds = List.of(alliance.getClubAId(), alliance.getClubBId());
        events.publish(new EventPayload.AllianceCreated(alliance.getId(), clubIds, members.findStaffIds(clubIds)));
        String clubName = clubs.findById(clubId).map(Club::getName).orElseThrow();
        leaderOf(partnerId).ifPresent(leaderId -> notifications.send(
                NotificationMessage.allianceAccepted(leaderId, partnerId, clubName)));
        return new AllianceDecisionResponse(requestId, AllianceRequestStatus.ACCEPTED, alliance.getId());
    }

    /** 거절은 알리지 않는다. 보낸 쪽은 보낸 요청 목록에서 본다. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AllianceDecisionResponse reject(long clubId, long requestId, long userId) {
        lockReceived(clubId, requestId, userId).reject();
        return new AllianceDecisionResponse(requestId, AllianceRequestStatus.REJECTED, null);
    }

    /** 연합 풀기. 이미 확정된 참가는 그대로 두고 새 신청만 막힌다 (BR-53). */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void end(long clubId, long allianceId, long userId) {
        Optional<Long> partnerId = alliances.findById(allianceId)
                .filter(found -> found.getClubAId() == clubId || found.getClubBId() == clubId)
                .map(found -> found.partnerOf(clubId));
        Map<Long, Club> locked = lockInOrder(clubId, partnerId.orElse(clubId));
        Club club = find(locked, clubId);
        requireLeader(clubId, userId);
        ClubAlliance alliance = partnerId.flatMap(id -> alliances.findByIdForUpdate(allianceId))
                .orElseThrow(() -> new BusinessException(ErrorCode.ALLIANCE_NOT_FOUND));
        alliances.delete(alliance);
        events.publish(new EventPayload.AllianceEnded(allianceId));
        long partner = alliance.partnerOf(clubId);
        leaderOf(partner).ifPresent(leaderId -> notifications.send(
                NotificationMessage.allianceEnded(leaderId, partner, club.getName())));
    }

    /** 두 클럽을 잠그고, 이 클럽이 받은 대기 중인 요청을 찾는다. */
    private ClubAllianceRequest lockReceived(long clubId, long requestId, long userId) {
        long partnerId = requests.findFromClubId(requestId, clubId).orElse(clubId);
        find(lockInOrder(clubId, partnerId), clubId);
        requireLeader(clubId, userId);
        ClubAllianceRequest request = requests.findByIdAndToClubId(requestId, clubId)
                .orElseThrow(() -> new BusinessException(ErrorCode.ALLIANCE_REQUEST_NOT_FOUND));
        if (request.statusAt(clock.instant()) != AllianceRequestStatus.PENDING) {
            throw new BusinessException(ErrorCode.ALLIANCE_REQUEST_NOT_PENDING);
        }
        return request;
    }

    /** 번호가 작은 클럽부터 잠근다. 두 요청이 서로를 기다리는 교착이 생기지 않는다. 없는 클럽은 결과에서 빠진다. */
    private Map<Long, Club> lockInOrder(long clubId, long otherClubId) {
        Map<Long, Club> locked = new HashMap<>();
        Stream.of(clubId, otherClubId).distinct().sorted()
                .forEach(id -> clubs.findByIdForUpdate(id).ifPresent(club -> locked.put(id, club)));
        return locked;
    }

    private static Club find(Map<Long, Club> locked, long clubId) {
        return Optional.ofNullable(locked.get(clubId))
                .orElseThrow(() -> new BusinessException(ErrorCode.CLUB_NOT_FOUND));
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

    private Optional<Long> leaderOf(long clubId) {
        return members.findByClubIdAndRole(clubId, ClubRole.LEADER).map(ClubMember::getUserId);
    }

    private Map<Long, Club> clubsById(Collection<Long> clubIds) {
        return clubs.findAllById(clubIds).stream().collect(Collectors.toMap(Club::getId, Function.identity()));
    }
}
