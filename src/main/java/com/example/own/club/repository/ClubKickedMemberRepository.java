package com.example.own.club.repository;

import com.example.own.club.domain.ClubKickedMember;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ClubKickedMemberRepository extends JpaRepository<ClubKickedMember, Long> {

    boolean existsByClubIdAndUserId(long clubId, long userId);

    /** 최근에 강퇴한 순 */
    Page<ClubKickedMember> findByClubIdOrderByKickedAtDescIdDesc(long clubId, Pageable pageable);

    @Query("select k.clubId from ClubKickedMember k where k.userId = :userId")
    Set<Long> findClubIdsByUserId(@Param("userId") long userId);

    @Query("select k.userId from ClubKickedMember k where k.clubId = :clubId")
    Set<Long> findUserIds(@Param("clubId") long clubId);

    /** 목록에 없으면 아무 일도 없다 */
    @Modifying
    @Query("delete from ClubKickedMember k where k.clubId = :clubId and k.userId = :userId")
    void deleteByClubIdAndUserId(@Param("clubId") long clubId, @Param("userId") long userId);

    @Modifying
    @Query("delete from ClubKickedMember k where k.clubId = :clubId")
    void deleteAllOfClub(@Param("clubId") long clubId);
}
