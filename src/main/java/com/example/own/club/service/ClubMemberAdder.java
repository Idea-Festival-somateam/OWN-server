package com.example.own.club.service;

import com.example.own.club.domain.Club;
import com.example.own.club.domain.ClubMember;
import com.example.own.club.repository.ClubMemberRepository;
import com.example.own.event.EventPayload;
import com.example.own.event.EventPublisher;
import java.time.Instant;
import org.springframework.stereotype.Component;

/** 클럽에 멤버 한 명을 넣는다. 바로 가입과 가입 승인이 같이 쓴다. */
@Component
class ClubMemberAdder {

    private final ClubMemberRepository members;
    private final EventPublisher events;

    ClubMemberAdder(ClubMemberRepository members, EventPublisher events) {
        this.members = members;
        this.events = events;
    }

    /**
     * 정원과 이미 멤버인지는 호출하는 쪽이 먼저 확인한다.
     *
     * @param club findByIdForUpdate로 잠근 클럽
     */
    ClubMember add(Club club, long userId, Instant now) {
        club.addMember();
        ClubMember member = members.save(ClubMember.member(club.getId(), userId, now));
        // 커밋된 뒤에만 나간다. Nest가 받아서 클럽 채팅방에 넣는다 (BR-49).
        events.publish(new EventPayload.ClubJoined(club.getId(), userId));
        return member;
    }
}
