package com.example.own.grade.service;

import com.example.own.grade.domain.OwnLevel;
import com.example.own.grade.repository.OwnLevelRepository;
import com.example.own.user.domain.Level;
import com.example.own.user.domain.Sport;
import java.util.Collection;
import java.util.EnumMap;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * OWN 등급 조회. 경기 결과가 반영된 적이 있으면 그 등급이고, 없으면 지금의 본인 수준이다 (PRD v2 BR-103).
 * AI 영상 등급에서 시작하는 것은 5단계에서 연결한다.
 */
@Component
public class OwnLevels {

    private final OwnLevelRepository levels;

    OwnLevels(OwnLevelRepository levels) {
        this.levels = levels;
    }

    /**
     * @param selfLevel 그 종목의 본인 수준. 정하지 않았으면 null
     * @return 기타 종목이거나, 반영된 결과도 본인 수준도 없으면 null
     */
    @Transactional(readOnly = true)
    public Level of(long userId, Sport sport, Level selfLevel) {
        if (sport == Sport.OTHER) {
            return null;
        }
        return levels.findByUserIdAndSport(userId, sport).map(OwnLevel::getLevel).orElse(selfLevel);
    }

    /** 여러 사람의 한 종목 등급. 경기 결과가 반영된 사람만 담는다. 없는 사람은 본인 수준이 OWN 등급이다. */
    @Transactional(readOnly = true)
    public Map<Long, Level> appliedOf(Collection<Long> userIds, Sport sport) {
        return levels.findByUserIdInAndSport(userIds, sport).stream()
                .collect(Collectors.toMap(OwnLevel::getUserId, OwnLevel::getLevel));
    }

    /** 경기 결과가 반영된 종목의 등급만 담는다. 없는 종목은 본인 수준이 OWN 등급이다. */
    @Transactional(readOnly = true)
    public Map<Sport, Level> appliedOf(long userId) {
        Map<Sport, Level> result = new EnumMap<>(Sport.class);
        levels.findByUserId(userId).forEach(level -> result.put(level.getSport(), level.getLevel()));
        return result;
    }
}
