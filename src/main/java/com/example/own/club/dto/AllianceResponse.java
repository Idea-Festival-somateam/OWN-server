package com.example.own.club.dto;

import com.example.own.club.domain.Club;
import com.example.own.club.domain.ClubAlliance;
import com.example.own.global.config.ClockConfig;
import java.time.OffsetDateTime;

/** 연합 클럽 목록의 항목 (contracts/api/09-club.md). club은 상대 클럽이다. */
public record AllianceResponse(long allianceId, ClubSummaryResponse club, OffsetDateTime alliedAt) {

    public static AllianceResponse of(ClubAlliance alliance, Club partner) {
        return new AllianceResponse(alliance.getId(), ClubSummaryResponse.of(partner),
                ClockConfig.toSeoul(alliance.getAlliedAt()));
    }
}
