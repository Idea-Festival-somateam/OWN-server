package com.example.own.club.repository;

import com.example.own.club.domain.ClubMember;
import com.example.own.club.domain.ClubRole;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClubMemberRepository extends JpaRepository<ClubMember, Long> {

    Optional<ClubMember> findByClubIdAndUserId(long clubId, long userId);

    /** 주어진 사람 중 그 클럽의 멤버 */
    List<ClubMember> findByClubIdAndUserIdIn(long clubId, Collection<Long> userIds);

    /** 그 사람이 가입한 클럽을 최근에 가입한 순으로 */
    Page<ClubMember> findByUserIdOrderByJoinedAtDescIdDesc(long userId, Pageable pageable);

    /** 클럽마다 한 명뿐인 역할(LEADER)을 찾을 때만 쓴다. */
    Optional<ClubMember> findByClubIdAndRole(long clubId, ClubRole role);

    /** 멤버 목록. 클럽장, 운영진, 멤버 순이고 같은 역할이면 먼저 가입한 순 */
    @Query(value = """
            select m from ClubMember m where m.clubId = :clubId
            order by case m.role when com.example.own.club.domain.ClubRole.LEADER then 0
                                 when com.example.own.club.domain.ClubRole.STAFF then 1 else 2 end,
                     m.joinedAt, m.id
            """,
            countQuery = "select count(m) from ClubMember m where m.clubId = :clubId")
    Page<ClubMember> findRoster(@Param("clubId") long clubId, Pageable pageable);

    @Query("select m.clubId from ClubMember m where m.userId = :userId")
    Set<Long> findClubIdsByUserId(@Param("userId") long userId);

    /** 주어진 클럽들의 클럽장과 운영진. 두 클럽에서 모두 운영하는 사람은 한 번만 나온다 */
    @Query("""
            select distinct m.userId from ClubMember m
            where m.clubId in :clubIds and m.role in (com.example.own.club.domain.ClubRole.LEADER,
                                                      com.example.own.club.domain.ClubRole.STAFF)
            order by m.userId
            """)
    List<Long> findStaffIds(@Param("clubIds") Collection<Long> clubIds);

    record Staff(long clubId, long userId) {
    }

    /** 주어진 클럽들의 클럽장과 운영진을 클럽마다. 두 클럽을 운영하는 사람은 두 번 나온다 */
    @Query("""
            select new com.example.own.club.repository.ClubMemberRepository$Staff(m.clubId, m.userId)
            from ClubMember m
            where m.clubId in :clubIds and m.role in (com.example.own.club.domain.ClubRole.LEADER,
                                                      com.example.own.club.domain.ClubRole.STAFF)
            order by m.id
            """)
    List<Staff> findStaffOf(@Param("clubIds") Collection<Long> clubIds);

    @Query("select m.userId from ClubMember m where m.clubId = :clubId")
    Set<Long> findUserIds(@Param("clubId") long clubId);

    @Modifying
    @Query("delete from ClubMember m where m.clubId = :clubId")
    void deleteAllOfClub(@Param("clubId") long clubId);
}
