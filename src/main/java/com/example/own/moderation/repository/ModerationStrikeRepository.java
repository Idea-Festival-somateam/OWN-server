package com.example.own.moderation.repository;

import com.example.own.moderation.domain.ModerationStrike;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ModerationStrikeRepository extends JpaRepository<ModerationStrike, Long> {

    /** 마지막으로 횟수가 오른 기록. 지금 횟수와 타임아웃은 여기서 나온다. */
    Optional<ModerationStrike> findFirstByUserIdOrderByIdDesc(long userId);
}
