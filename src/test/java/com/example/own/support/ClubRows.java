package com.example.own.support;

import com.example.own.club.domain.ClubJoinType;
import com.example.own.club.domain.ClubNames;
import com.example.own.club.domain.ClubRole;
import org.springframework.jdbc.core.JdbcTemplate;

/** 테스트에 필요한 클럽을 DB에 바로 넣는다. 배드민턴, 광주 북구 클럽이고 소개와 사진은 없다. */
public final class ClubRows {

    private ClubRows() {
    }

    /** 클럽장 한 명만 있는 클럽 */
    public static long insert(JdbcTemplate jdbc, String name, long leaderId, int capacity, ClubJoinType joinType) {
        jdbc.update("""
                insert into clubs (name, name_key, sport, region, capacity, member_count, join_type, created_at)
                values (?, ?, 'BADMINTON', 'BUK_GU', ?, 0, ?, '2026-12-01 00:00:00')
                """, name, ClubNames.key(name), capacity, joinType.name());
        long clubId = jdbc.queryForObject("select id from clubs where name_key = ?", Long.class, ClubNames.key(name));
        addMember(jdbc, clubId, leaderId, ClubRole.LEADER);
        return clubId;
    }

    public static void addMember(JdbcTemplate jdbc, long clubId, long userId, ClubRole role) {
        jdbc.update("insert into club_members (club_id, user_id, role, joined_at) values (?, ?, ?, '2026-12-01 00:00:00')",
                clubId, userId, role.name());
        jdbc.update("update clubs set member_count = member_count + 1 where id = ?", clubId);
    }
}
