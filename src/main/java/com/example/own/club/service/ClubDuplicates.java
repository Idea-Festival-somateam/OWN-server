package com.example.own.club.service;

import com.example.own.club.domain.Club;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import java.util.Locale;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * clubs 테이블의 유니크 제약 위반을 중복 에러로 바꾼다. 만들기와 수정이 같이 쓴다.
 * 먼저 중복을 조회해도 같은 이름으로 동시에 저장하면 DB 제약에 걸리므로, 그때도 같은 에러로 알린다.
 */
final class ClubDuplicates {

    private ClubDuplicates() {
    }

    /** 이름 제약이면 CLUB_NAME_DUPLICATED를, 아니면 받은 예외를 그대로 돌려준다. */
    static RuntimeException translate(DataIntegrityViolationException e) {
        // DB마다 제약 이름 앞뒤에 테이블 이름 등이 붙는다 (예: MySQL은 clubs.uk_clubs_name_key)
        if (e.getCause() instanceof ConstraintViolationException violation && violation.getConstraintName() != null
                && violation.getConstraintName().toLowerCase(Locale.ROOT).contains(Club.UNIQUE_NAME)) {
            return new BusinessException(ErrorCode.CLUB_NAME_DUPLICATED);
        }
        return e;
    }
}
