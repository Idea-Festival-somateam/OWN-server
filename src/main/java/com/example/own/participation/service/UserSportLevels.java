package com.example.own.participation.service;

import com.example.own.user.domain.Level;
import com.example.own.user.domain.Sport;
import com.example.own.user.repository.UserRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 프로필의 관심 종목(SportPreference)에서 종목별 수준을 읽는다 (PRD BR-19).
 * 기타(OTHER) 종목을 여러 개 등록했으면 먼저 등록한 것을 쓴다.
 */
@Component
class UserSportLevels implements SportLevels {

    private final UserRepository users;

    UserSportLevels(UserRepository users) {
        this.users = users;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Level> levelOf(long userId, Sport sport) {
        List<Level> levels = users.findSportLevels(userId, sport);
        return levels.isEmpty() ? Optional.empty() : Optional.of(levels.get(0));
    }
}
