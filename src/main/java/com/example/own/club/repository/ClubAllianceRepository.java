package com.example.own.club.repository;

import com.example.own.club.domain.ClubAlliance;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ClubAllianceRepository extends JpaRepository<ClubAlliance, Long> {

    /** @param clubAId 두 클럽 중 번호가 작은 클럽 */
    boolean existsByClubAIdAndClubBId(long clubAId, long clubBId);

    /** 그 클럽의 연합을 최근에 맺은 순으로 */
    @Query("""
            select a from ClubAlliance a where a.clubAId = :clubId or a.clubBId = :clubId
            order by a.alliedAt desc, a.id desc
            """)
    Page<ClubAlliance> findOfClub(@Param("clubId") long clubId, Pageable pageable);

    /** 그 클럽의 연합 번호. 잠글 순서에 맞게 작은 것부터 */
    @Query("select a.id from ClubAlliance a where a.clubAId = :clubId or a.clubBId = :clubId order by a.id")
    List<Long> findIdsOfClub(@Param("clubId") long clubId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from ClubAlliance a where a.id = :id")
    Optional<ClubAlliance> findByIdForUpdate(@Param("id") long id);

    /** 주어진 클럽 중 하나와 연합한 클럽 */
    @Query("""
            select case when a.clubAId in :clubIds then a.clubBId else a.clubAId end from ClubAlliance a
            where a.clubAId in :clubIds or a.clubBId in :clubIds
            """)
    Set<Long> findPartnerIds(@Param("clubIds") Collection<Long> clubIds);
}
