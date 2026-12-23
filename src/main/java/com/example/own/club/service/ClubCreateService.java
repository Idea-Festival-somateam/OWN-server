package com.example.own.club.service;

import com.example.own.club.domain.Club;
import com.example.own.club.domain.ClubMember;
import com.example.own.club.domain.ClubNames;
import com.example.own.club.domain.ClubPolicy;
import com.example.own.club.dto.ClubCreateRequest;
import com.example.own.club.dto.ClubDetailResponse;
import com.example.own.club.repository.ClubMemberRepository;
import com.example.own.club.repository.ClubRepository;
import com.example.own.event.EventPayload;
import com.example.own.event.EventPublisher;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.user.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 클럽 만들기 (PRD v2 BR-31~36). 회원이면 누구나, 개수 제한 없이 만들고 만든 사람이 클럽장이 된다. */
@Service
public class ClubCreateService {

    private final ClubRepository clubs;
    private final ClubMemberRepository members;
    private final UserRepository users;
    private final ClubImageUrls clubImageUrls;
    private final EventPublisher events;
    private final ClubDetailAssembler assembler;
    private final Clock clock;

    ClubCreateService(ClubRepository clubs, ClubMemberRepository members, UserRepository users,
                      ClubImageUrls clubImageUrls, EventPublisher events, ClubDetailAssembler assembler, Clock clock) {
        this.clubs = clubs;
        this.members = members;
        this.users = users;
        this.clubImageUrls = clubImageUrls;
        this.events = events;
        this.assembler = assembler;
        this.clock = clock;
    }

    /** @param userId 인증 토큰에서 꺼낸 사용자 ID */
    @Transactional
    public ClubDetailResponse create(long userId, ClubCreateRequest request) {
        if (!users.existsById(userId)) {
            throw new BusinessException(ErrorCode.USER_NOT_FOUND);
        }
        String name = ClubPolicy.validateName(request.name());
        String sportOther = ClubPolicy.validateSportOther(request.sport(), request.sportOther());
        ClubPolicy.validateCapacity(request.capacity());
        String imageUrl = emptyToNull(request.imageUrl());
        if (imageUrl != null) {
            clubImageUrls.validate(userId, imageUrl);
        }
        if (clubs.existsByNameKey(ClubNames.key(name))) {
            throw new BusinessException(ErrorCode.CLUB_NAME_DUPLICATED);
        }

        Instant now = clock.instant();
        Club club = Club.create(name, request.sport(), sportOther, request.region(),
                emptyToNull(request.description()), imageUrl, request.capacity(), request.joinType(), now);
        try {
            // 같은 이름으로 동시에 만들면 위 확인을 둘 다 통과한다. 그때는 DB 유니크 제약이 하나만 남긴다.
            clubs.saveAndFlush(club);
        } catch (DataIntegrityViolationException e) {
            throw ClubDuplicates.translate(e);
        }
        members.save(ClubMember.leader(club.getId(), userId, now));
        // 커밋된 뒤에만 나간다. Nest가 받아서 클럽 채팅방을 만든다 (BR-49).
        events.publish(new EventPayload.ClubCreated(club.getId(), userId));
        return assembler.assemble(club, userId);
    }

    private static String emptyToNull(String value) {
        return value == null || value.isEmpty() ? null : value;
    }
}
