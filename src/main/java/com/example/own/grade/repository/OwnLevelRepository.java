package com.example.own.grade.repository;

import com.example.own.grade.domain.OwnLevel;
import com.example.own.user.domain.Sport;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OwnLevelRepository extends JpaRepository<OwnLevel, Long> {

    List<OwnLevel> findByUserId(long userId);

    Optional<OwnLevel> findByUserIdAndSport(long userId, Sport sport);

    List<OwnLevel> findByUserIdInAndSport(Collection<Long> userIds, Sport sport);
}
