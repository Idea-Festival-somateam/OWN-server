package com.example.own.participation.service;

import com.example.own.user.domain.Level;
import com.example.own.user.domain.Sport;
import java.util.Optional;

/**
 * 회원이 그 종목에 정해 둔 운동 수준 (PRD BR-02, BR-19). 참가 조건의 수준 검사에 쓴다.
 * 구현은 프로필의 관심 종목에서 읽는 {@link UserSportLevels}다.
 */
public interface SportLevels {

    /** @return 수준을 정하지 않았으면 비어 있다 */
    Optional<Level> levelOf(long userId, Sport sport);
}
