package com.example.own.auth.service;

import com.example.own.auth.domain.Terms;
import com.example.own.auth.domain.TermsAgreement;
import com.example.own.auth.repository.TermsAgreementRepository;
import com.example.own.user.domain.User;
import com.example.own.user.repository.UserRepository;
import com.example.own.user.service.UserDuplicates;
import java.time.Instant;
import java.util.List;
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
            throw UserDuplicates.translate(e);
        }
        agreementRepository.saveAll(agreedTerms.stream()
                .map(terms -> new TermsAgreement(user, terms, agreedAt))
                .toList());
        return user;
    }
}
