package com.example.own.participation.repository;

import com.example.own.participation.domain.Participation;
import com.example.own.participation.domain.ParticipationStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ParticipationRepository extends JpaRepository<Participation, Long> {

    /** 그 사람의 확정된 참가. 한 모임에 하나뿐이다. */
    Optional<Participation> findByPostIdAndUserIdAndStatus(long postId, long userId, ParticipationStatus status);

    boolean existsByPostIdAndUserIdAndStatus(long postId, long userId, ParticipationStatus status);

    /** 모집글의 참가 기록을 신청한 순서대로 */
    List<Participation> findByPostIdAndStatusOrderByIdAsc(long postId, ParticipationStatus status);
}
