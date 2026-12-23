package com.example.own.club.service;

import com.example.own.club.domain.Club;
import com.example.own.club.domain.ClubAlliance;
import com.example.own.club.domain.ClubMember;
import com.example.own.club.domain.ClubRole;
import com.example.own.club.repository.ClubAllianceRepository;
import com.example.own.club.repository.ClubAllianceRequestRepository;
import com.example.own.club.repository.ClubMemberRepository;
import com.example.own.event.EventPayload;
import com.example.own.event.EventPublisher;
import com.example.own.notification.service.NotificationMessage;
import com.example.own.notification.service.NotificationSender;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * 클럽의 역할 변경과 해체를 연합에 맞춘다 (PRD v2 BR-47, BR-52).
 * 클럽 행을 잠근 트랜잭션(READ COMMITTED) 안에서 부른다. 연합 행은 클럽 행 다음에, 번호가 작은 것부터 잠근다.
 */
@Component
class ClubAllianceSync {

    private final ClubAllianceRepository alliances;
    private final ClubAllianceRequestRepository requests;
    private final ClubMemberRepository members;
    private final EventPublisher events;
    private final NotificationSender notifications;

    ClubAllianceSync(ClubAllianceRepository alliances, ClubAllianceRequestRepository requests,
                     ClubMemberRepository members, EventPublisher events, NotificationSender notifications) {
        this.alliances = alliances;
        this.requests = requests;
        this.members = members;
        this.events = events;
        this.notifications = notifications;
    }

    /**
     * 연합 채팅방에 들어가거나 빠지게 한다. 두 클럽에서 모두 운영하던 사람은 한쪽에서 빠져도 방에 남는다.
     *
     * @param after 바뀐 뒤의 역할. 클럽을 나갔거나 강퇴됐으면 null
     */
    void roleChanged(long clubId, long userId, ClubRole before, ClubRole after) {
        boolean joined = after != null && after.isStaffOrLeader();
        if (before.isStaffOrLeader() == joined) {
            return;
        }
        for (ClubAlliance alliance : lockAll(clubId)) {
            // 연합 행을 잠근 뒤에 봐야, 상대 클럽에서 같은 사람의 역할이 동시에 바뀌어도 한쪽은 바뀐 값을 본다
            boolean staffOfPartner = members.findByClubIdAndUserId(alliance.partnerOf(clubId), userId)
                    .filter(member -> member.getRole().isStaffOrLeader())
                    .isPresent();
            if (!staffOfPartner) {
                events.publish(joined ? new EventPayload.AllianceJoined(alliance.getId(), userId)
                        : new EventPayload.AllianceLeft(alliance.getId(), userId));
            }
        }
    }

    /** 해체하면 연합이 모두 풀리고 연합 요청은 없어진다. 상대 클럽장에게 알린다. */
    void disbanded(Club club) {
        List<ClubAlliance> ended = lockAll(club.getId());
        for (ClubAlliance alliance : ended) {
            long partnerId = alliance.partnerOf(club.getId());
            events.publish(new EventPayload.AllianceEnded(alliance.getId()));
            members.findByClubIdAndRole(partnerId, ClubRole.LEADER).map(ClubMember::getUserId)
                    .ifPresent(leaderId -> notifications.send(
                            NotificationMessage.allianceEnded(leaderId, partnerId, club.getName())));
        }
        alliances.deleteAll(ended);
        requests.deleteAllOfClub(club.getId());
    }

    private List<ClubAlliance> lockAll(long clubId) {
        return alliances.findIdsOfClub(clubId).stream()
                .map(alliances::findByIdForUpdate)
                .flatMap(Optional::stream)
                .toList();
    }
}
