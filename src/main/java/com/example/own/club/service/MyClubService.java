package com.example.own.club.service;

import com.example.own.club.domain.Club;
import com.example.own.club.domain.ClubJoinRequest;
import com.example.own.club.domain.ClubMember;
import com.example.own.club.domain.ClubRole;
import com.example.own.club.dto.ClubSummaryResponse;
import com.example.own.club.dto.MyClubResponse;
import com.example.own.club.dto.MyClubStatus;
import com.example.own.club.dto.MyJoinRequestResponse;
import com.example.own.club.repository.ClubJoinRequestRepository;
import com.example.own.club.repository.ClubMemberRepository;
import com.example.own.club.repository.ClubRepository;
import com.example.own.global.config.ClockConfig;
import com.example.own.global.page.PageResponse;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 내 클럽: 가입한 클럽(최근에 가입한 순)과 가입 신청이 대기 중인 클럽(최근에 신청한 순). */
@Service
public class MyClubService {

    private final ClubRepository clubs;
    private final ClubMemberRepository members;
    private final ClubJoinRequestRepository joinRequests;
    private final Clock clock;

    MyClubService(ClubRepository clubs, ClubMemberRepository members, ClubJoinRequestRepository joinRequests,
                  Clock clock) {
        this.clubs = clubs;
        this.members = members;
        this.joinRequests = joinRequests;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PageResponse<MyClubResponse> list(long userId, MyClubStatus status, int page, int size) {
        Pageable pageable = PageRequest.of(page, size);
        return status == MyClubStatus.PENDING ? pending(userId, pageable) : joined(userId, pageable);
    }

    private PageResponse<MyClubResponse> joined(long userId, Pageable pageable) {
        Page<ClubMember> found = members.findByUserIdOrderByJoinedAtDescIdDesc(userId, pageable);
        Map<Long, Club> byId = clubsById(found.map(ClubMember::getClubId).getContent());
        List<MyClubResponse> content = found.stream()
                .map(member -> new MyClubResponse(summary(byId, member.getClubId()), member.getRole().name(),
                        ClockConfig.toSeoul(member.getJoinedAt()), null))
                .toList();
        return PageResponse.of(content, pageable.getPageNumber(), pageable.getPageSize(), found.getTotalElements());
    }

    /** 기한이 지난 신청은 만료 작업이 늦어도 서버 시간으로 판단해서 뺀다. */
    private PageResponse<MyClubResponse> pending(long userId, Pageable pageable) {
        Page<ClubJoinRequest> found = joinRequests.findMyWaiting(userId, clock.instant(), pageable);
        Map<Long, Club> byId = clubsById(found.map(ClubJoinRequest::getClubId).getContent());
        List<MyClubResponse> content = found.stream()
                .map(request -> new MyClubResponse(summary(byId, request.getClubId()), ClubRole.NOT_A_MEMBER, null,
                        MyJoinRequestResponse.of(request)))
                .toList();
        return PageResponse.of(content, pageable.getPageNumber(), pageable.getPageSize(), found.getTotalElements());
    }

    private Map<Long, Club> clubsById(List<Long> ids) {
        return clubs.findAllById(ids).stream().collect(Collectors.toMap(Club::getId, Function.identity()));
    }

    private static ClubSummaryResponse summary(Map<Long, Club> byId, long clubId) {
        Club club = byId.get(clubId);
        if (club == null) {
            throw new IllegalStateException("멤버나 신청이 가리키는 클럽이 없다: clubId=" + clubId);
        }
        return ClubSummaryResponse.of(club);
    }
}
