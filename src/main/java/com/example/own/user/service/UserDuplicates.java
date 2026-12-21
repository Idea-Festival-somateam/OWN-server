package com.example.own.user.service;

import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.user.domain.User;
import java.util.Locale;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * users 테이블의 유니크 제약 위반을 중복 에러로 바꾼다. 가입과 닉네임 변경이 같이 쓴다.
 * 먼저 중복을 조회해도 같은 값으로 동시에 저장하면 DB 제약에 걸리므로, 그때도 같은 에러로 알린다.
 */
public final class UserDuplicates {

    private UserDuplicates() {
    }

    /** 이메일·닉네임 제약이면 그 에러를, 아니면 받은 예외를 그대로 돌려준다. */
    public static RuntimeException translate(DataIntegrityViolationException e) {
        if (e.getCause() instanceof ConstraintViolationException violation && violation.getConstraintName() != null) {
            // DB마다 앞뒤에 테이블 이름 등이 붙는다 (예: MySQL은 users.uk_users_email)
            String name = violation.getConstraintName().toLowerCase(Locale.ROOT);
            if (name.contains(User.UNIQUE_EMAIL)) {
                return new BusinessException(ErrorCode.EMAIL_ALREADY_REGISTERED);
            }
            if (name.contains(User.UNIQUE_NICKNAME)) {
                return new BusinessException(ErrorCode.NICKNAME_DUPLICATED);
            }
        }
        return e;
    }
}
