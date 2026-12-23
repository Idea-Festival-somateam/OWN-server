package com.example.own.club.service;

import com.example.own.club.repository.ClubAllianceRepository;
import com.example.own.club.repository.ClubMemberRepository;
import com.example.own.club.repository.ClubRepository;
import com.example.own.user.domain.Region;
import com.example.own.user.domain.RegionCatalog;
import com.example.own.user.domain.Sport;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** 홍보할 비슷한 클럽 찾기 (PRD v2 BR-51, BR-88). */
@Component
public class ClubPromotionTargets {

    private final ClubRepository clubs;
    private final ClubMemberRepository members;
    private final ClubAllianceRepository alliances;

    ClubPromotionTargets(ClubRepository clubs, ClubMemberRepository members, ClubAllianceRepository alliances) {
        this.clubs = clubs;
        this.members = members;
        this.alliances = alliances;
    }

    /**
     * 같은 종목의 다른 클럽을 연합 클럽, 모임과 같은 시·군·구, 같은 시·도의 다른 시·군·구 순으로. 같은 단계에서는 번호 순이다.
     *
     * @param ownClubId 모집글의 클럽. 개인 모집글이면 null이고 연합 클럽도 없다
     */
    public List<Long> similarClubIds(Long ownClubId, Sport sport, Region region) {
        Set<Long> ordered = new LinkedHashSet<>();
        if (ownClubId != null) {
            Set<Long> allied = alliances.findPartnerIds(Set.of(ownClubId));
            if (!allied.isEmpty()) {
                ordered.addAll(clubs.findIdsBySport(allied, sport));
            }
        }
        ordered.addAll(clubs.findIdsBySportAndRegions(sport, List.of(region)));
        ordered.addAll(clubs.findIdsBySportAndRegions(sport,
                RegionCatalog.get().sigungusOf(region.sido().code())));
        ordered.remove(ownClubId);
        return new ArrayList<>(ordered);
    }

    /** 클럽마다 클럽장과 운영진 */
    public Map<Long, List<Long>> staffOf(Collection<Long> clubIds) {
        return members.findStaffOf(clubIds).stream().collect(Collectors.groupingBy(
                ClubMemberRepository.Staff::clubId,
                Collectors.mapping(ClubMemberRepository.Staff::userId, Collectors.toList())));
    }
}
