package com.example.own.auth.service;

import com.example.own.auth.domain.Terms;
import com.example.own.auth.domain.TermsAgreement;
import com.example.own.auth.repository.TermsAgreementRepository;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.user.domain.User;
import com.example.own.user.repository.UserRepository;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** 회원과 약관 동의를 한 트랜잭션으로 저장한다. 비밀번호 해시와 Redis 작업은 트랜잭션 밖(SignupService)에서 한다. */
@Component
public class UserRegistrar {

    private final UserRepository userRepository;
    private final TermsAgreementRepository agreementRepository;

    public UserRegistrar(UserRepository userRepository, TermsAgreementRepository agreementRepository) {
        this.userRepository = userRepository;
        this.agreementRepository = agreementRepository;
    }

    /** 같은 이메일이나 닉네임으로 동시에 가입하면 DB 유니크 제약에 걸린다. 그때도 중복 에러로 알린다. */
    @Transactional
    public User register(User user, List<Terms> agreedTerms, Instant agreedAt) {
        try {
            userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            throw duplicated(e);
        }
        agreementRepository.saveAll(agreedTerms.stream()
                .map(terms -> new TermsAgreement(user, terms, agreedAt))
                .toList());
        return user;
    }

    private static RuntimeException duplicated(DataIntegrityViolationException e) {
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
