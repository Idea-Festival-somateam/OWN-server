package com.example.own.club.repository;

import com.example.own.club.domain.ClubMember;
import com.example.own.club.domain.ClubRole;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClubMemberRepository extends JpaRepository<ClubMember, Long> {

    Optional<ClubMember> findByClubIdAndUserId(long clubId, long userId);

    /** 클럽마다 한 명뿐인 역할(LEADER)을 찾을 때만 쓴다. */
    Optional<ClubMember> findByClubIdAndRole(long clubId, ClubRole role);
}
