package com.example.own.club.service;

import com.example.own.club.domain.Club;
import com.example.own.club.dto.ClubSummaryResponse;
import com.example.own.club.repository.ClubRepository;
import com.example.own.club.repository.ClubSpecs;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.global.page.PageResponse;
import com.example.own.user.domain.Region;
import com.example.own.user.domain.Sport;
import com.example.own.user.domain.SportPreference;
import com.example.own.user.domain.User;
import com.example.own.user.repository.UserRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 클럽 목록·이름 검색·맞춤 추천. 모두 최근에 만든 순이다.
 * 차단 관계인 사람의 클럽도 나온다. 차단 관계여도 같은 클럽에 가입할 수 있다 (PRD v2 BR-39).
 */
@Service
public class ClubListService {

    private static final Sort NEWEST = Sort.by(Sort.Direction.DESC, "createdAt", "id");

    private final ClubRepository clubs;
    private final UserRepository users;

    ClubListService(ClubRepository clubs, UserRepository users) {
        this.clubs = clubs;
        this.users = users;
    }

    /** 비회원도 볼 수 있다. q가 없거나 공백뿐이면, region·sport가 비었으면 그 조건으로 거르지 않는다. */
    @Transactional(readOnly = true)
    public PageResponse<ClubSummaryResponse> list(String q, List<Region> regions, List<Sport> sports, int page,
                                                  int size) {
        List<Specification<Club>> conditions = new ArrayList<>();
        if (q != null && !q.isBlank()) {
            conditions.add(ClubSpecs.nameContains(q.strip()));
        }
        // "SOCCER,"처럼 빈 항목을 보내면 null이 섞인다
        regions = withoutNulls(regions);
        sports = withoutNulls(sports);
        if (!regions.isEmpty()) {
            conditions.add(ClubSpecs.regionIn(regions));
        }
        if (!sports.isEmpty()) {
            conditions.add(ClubSpecs.sportIn(sports));
        }
        return search(Specification.allOf(conditions), PageRequest.of(page, size, NEWEST));
    }

    /**
     * 맞춤 추천 (PRD v2 BR-112). 내 관심 종목이면서 내 활동 지역인 클럽에서 이미 가입한 곳, 강퇴된 곳, 기타 종목을 뺀다.
     * 신청 중인 클럽은 나올 수 있다. 관심 종목이나 활동 지역이 없으면 빈 목록이다.
     */
    @Transactional(readOnly = true)
    public PageResponse<ClubSummaryResponse> recommended(long userId, int page, int size) {
        User user = users.findById(userId).orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        List<Sport> sports = user.getSports().stream()
                .map(SportPreference::getSport)
                .filter(sport -> sport != Sport.OTHER)
                .toList();
        List<Region> regions = List.copyOf(user.getRegions());
        if (sports.isEmpty() || regions.isEmpty()) {
            return PageResponse.of(List.of(), page, size, 0);
        }
        Specification<Club> condition = Specification.allOf(
                ClubSpecs.sportIn(sports), ClubSpecs.regionIn(regions), ClubSpecs.notJoinedBy(userId),
                ClubSpecs.notKickedFrom(userId));
        return search(condition, PageRequest.of(page, size, NEWEST));
    }

    private static <T> List<T> withoutNulls(List<T> values) {
        return values == null ? List.of() : values.stream().filter(Objects::nonNull).toList();
    }

    private PageResponse<ClubSummaryResponse> search(Specification<Club> condition, Pageable pageable) {
        Page<Club> found = clubs.findAll(condition, pageable);
        return PageResponse.of(found.map(ClubSummaryResponse::of).getContent(),
                pageable.getPageNumber(), pageable.getPageSize(), found.getTotalElements());
    }
}
