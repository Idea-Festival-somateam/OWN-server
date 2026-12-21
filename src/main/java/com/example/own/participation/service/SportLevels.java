package com.example.own.participation.service;

import com.example.own.user.domain.Level;
import com.example.own.user.domain.Sport;
import java.util.Optional;

/**
 * 회원이 그 종목에 정해 둔 운동 수준 (PRD BR-02, BR-19). 참가 조건의 수준 검사에 쓴다.
 * 수준 저장은 프로필 기능(FR-PROF, #23)이 만든다. 그 기능이 생기면 이 인터페이스를 구현한 빈을 두면 {@link NoSportLevels} 대신 쓰인다.
 */
public interface SportLevels {

    /** @return 수준을 정하지 않았으면 비어 있다 */
    Optional<Level> levelOf(long userId, Sport sport);
}
