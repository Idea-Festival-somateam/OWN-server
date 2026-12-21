package com.example.own.participation.service;

import com.example.own.user.domain.Level;
import com.example.own.user.domain.Sport;
import java.util.Optional;
import org.springframework.context.annotation.Fallback;
import org.springframework.stereotype.Component;

/**
 * 프로필 기능이 생기기 전의 임시 구현. 모든 회원이 어떤 종목에도 수준을 정하지 않은 것으로 본다.
 * 그래서 수준 조건이 걸린 모집글은 LEVEL_NOT_SET으로 막히고, 조건에 안 맞는 사람이 확정되는 일은 없다.
 * 다른 {@link SportLevels} 빈이 생기면 그쪽이 우선한다.
 */
@Fallback
@Component
class NoSportLevels implements SportLevels {

    @Override
    public Optional<Level> levelOf(long userId, Sport sport) {
        return Optional.empty();
    }
}
