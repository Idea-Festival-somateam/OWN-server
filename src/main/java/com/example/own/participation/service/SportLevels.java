package com.example.own.participation.service;

import com.example.own.user.domain.Level;
import com.example.own.user.domain.Sport;
import java.util.Optional;

/**
 * 회원이 그 종목에 정해 둔 운동 수준 (PRD BR-02, BR-19). 참가 조건의 수준 검사에 쓴다.
 * 수준은 프로필의 관심 종목에 저장돼 있다 (PUT /v1/me/preferences).
 */
public interface SportLevels {

    /**
     * @param sportOther 종목이 기타(OTHER)일 때 모집글의 종목 이름. 기타가 아니면 무시한다
     * @return 수준을 정하지 않았으면 비어 있다
     */
    Optional<Level> levelOf(long userId, Sport sport, String sportOther);
}
