package com.example.own.participation.service;

import com.example.own.user.domain.Level;
import com.example.own.user.domain.Sport;
import com.example.own.user.domain.SportPreference;
import com.example.own.user.repository.UserRepository;
import java.util.Collection;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 프로필의 관심 종목에서 그 종목의 수준을 찾는다. 관심 종목에 없으면 수준을 정하지 않은 것이다 (PRD BR-02).
 * 기타(OTHER) 종목은 이름까지 같아야 같은 종목이다. 프로필 저장과 같이 앞뒤 공백과 대소문자는 무시한다.
 */
@Component
class UserSportLevels implements SportLevels {

    private final UserRepository users;

    UserSportLevels(UserRepository users) {
        this.users = users;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Level> levelOf(long userId, Sport sport, String sportOther) {
        return users.findById(userId).flatMap(user -> user.getSports().stream()
                .filter(preference -> preference.getSport() == sport)
                .filter(preference -> sport != Sport.OTHER || sameName(preference.getSportOther(), sportOther))
                .map(SportPreference::getLevel)
                .findFirst());
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, Level> levelsOf(Collection<Long> userIds, Sport sport, String sportOther) {
        return users.findSportLevels(userIds, sport).stream()
                .filter(row -> sport != Sport.OTHER || sameName(row.sportOther(), sportOther))
                .collect(Collectors.toMap(UserRepository.SportLevelRow::userId, UserRepository.SportLevelRow::level,
                        (first, later) -> first));
    }

    private static boolean sameName(String a, String b) {
        return normalize(a).equals(normalize(b));
    }

    private static String normalize(String name) {
        return name == null ? "" : name.strip().toLowerCase(Locale.ROOT);
    }
}
