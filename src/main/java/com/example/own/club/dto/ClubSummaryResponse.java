package com.example.own.club.dto;

import com.example.own.club.domain.Club;
import com.example.own.club.domain.ClubJoinType;
import com.example.own.user.domain.Region;
import com.example.own.user.domain.Sport;

/** ClubSummary (contracts/api/09-club.md의 클럽 객체). 목록·카드에 쓴다. 인원과 정원은 클럽장을 포함한다. */
public record ClubSummaryResponse(
        long clubId,
        String name,
        Sport sport,
        String sportOther,
        Region region,
        String imageUrl,
        int memberCount,
        int capacity,
        ClubJoinType joinType) {

    public static ClubSummaryResponse of(Club club) {
        return new ClubSummaryResponse(club.getId(), club.getName(), club.getSport(), club.getSportOther(),
                club.getRegion(), club.getImageUrl(), club.getMemberCount(), club.getCapacity(), club.getJoinType());
    }
}
