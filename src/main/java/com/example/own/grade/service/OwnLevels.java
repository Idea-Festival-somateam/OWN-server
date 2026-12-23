package com.example.own.grade.service;

import com.example.own.grade.domain.OwnLevel;
import com.example.own.grade.repository.OwnLevelRepository;
import com.example.own.user.domain.Level;
import com.example.own.user.domain.Sport;
import com.example.own.video.service.VideoGrades;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * OWN 등급 조회. 경기 결과가 반영된 적이 있으면 그 등급이고, 없으면 지금의 AI 영상 종목 등급, 그것도 없으면 지금의 본인 수준이다
 * (PRD v2 BR-103).
 */
@Component
public class OwnLevels {

    private final OwnLevelRepository levels;
    private final VideoGrades videoGrades;

    OwnLevels(OwnLevelRepository levels, VideoGrades videoGrades) {
        this.levels = levels;
        this.videoGrades = videoGrades;
    }

    /**
     * @param selfLevel 그 종목의 본인 수준. 정하지 않았으면 null
     * @return 기타 종목이거나, 반영된 결과도 영상 등급도 본인 수준도 없으면 null
     */
    @Transactional(readOnly = true)
    public Level of(long userId, Sport sport, Level selfLevel) {
        if (sport == Sport.OTHER) {
            return null;
        }
        return levels.findByUserIdAndSport(userId, sport).map(OwnLevel::getLevel)
                .orElseGet(() -> videoGrades.levelsOf(List.of(userId), sport).getOrDefault(userId, selfLevel));
    }

    /** 여러 사람의 한 종목 등급. 경기 결과가 반영됐거나 영상 등급이 있는 사람만 담는다. 없는 사람은 본인 수준이 OWN 등급이다. */
    @Transactional(readOnly = true)
    public Map<Long, Level> gradedOf(Collection<Long> userIds, Sport sport) {
        Map<Long, Level> result = new HashMap<>(videoGrades.levelsOf(userIds, sport));
        levels.findByUserIdInAndSport(userIds, sport).forEach(level -> result.put(level.getUserId(), level.getLevel()));
        return result;
    }

    /** 경기 결과가 반영됐거나 영상 등급이 있는 종목만 담는다. 없는 종목은 본인 수준이 OWN 등급이다. */
    @Transactional(readOnly = true)
    public Map<Sport, Level> gradedOf(long userId) {
        Map<Sport, Level> result = videoGrades.levelsOf(userId);
        levels.findByUserId(userId).forEach(level -> result.put(level.getSport(), level.getLevel()));
        return result;
    }
}
