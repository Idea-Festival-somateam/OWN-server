package com.example.own.auth.service;

import com.example.own.auth.domain.SignupPolicy;
import com.example.own.auth.domain.Terms;
import com.example.own.auth.domain.TermsCatalog;
import com.example.own.auth.dto.LoginResponse;
import com.example.own.auth.dto.SignupRequest;
import com.example.own.global.config.ClockConfig;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.user.domain.Nicknames;
import com.example.own.user.domain.User;
import com.example.own.user.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/** 회원가입 (PRD FR-AUTH-01, FR-AUTH-08, BR-13). 가입하면 바로 로그인된다. */
@Service
public class SignupService {

    private final UserRepository userRepository;
    private final UserRegistrar registrar;
    private final TermsCatalog termsCatalog;
    private final PasswordEncoder passwordEncoder;
    private final LoginTokenIssuer tokenIssuer;
    private final Clock clock;

    public SignupService(UserRepository userRepository, UserRegistrar registrar,
                         TermsCatalog termsCatalog, PasswordEncoder passwordEncoder, LoginTokenIssuer tokenIssuer,
                         Clock clock) {
        this.userRepository = userRepository;
        this.registrar = registrar;
        this.termsCatalog = termsCatalog;
        this.passwordEncoder = passwordEncoder;
        this.tokenIssuer = tokenIssuer;
        this.clock = clock;
    }

    public LoginResponse signUp(SignupRequest request) {
        Instant now = clock.instant();
        if (!SignupPolicy.isValidPassword(request.password())) {
            throw new BusinessException(ErrorCode.PASSWORD_POLICY_VIOLATION);
        }
        List<Terms> agreedTerms = agreedTerms(request.agreements());
        if (userRepository.existsByNicknameKey(Nicknames.key(request.nickname()))) {
            throw new BusinessException(ErrorCode.NICKNAME_DUPLICATED);
        }
        User user = registrar.register(
                User.signUp(passwordEncoder.encode(request.password()), request.nickname(), now),
                agreedTerms, now);
        // 관심 종목과 활동 지역은 가입한 뒤에 설정하므로 항상 false다
        return LoginResponse.of(tokenIssuer.issue(user.getId()), user, false);
    }

    /** 지금 버전의 약관 중 동의한 것. 예전 버전에 동의한 것은 동의로 보지 않는다. */
    private List<Terms> agreedTerms(List<SignupRequest.Agreement> agreements) {
        List<Terms> agreed = new ArrayList<>();
        for (Terms terms : termsCatalog.current()) {
            boolean isAgreed = agreements.stream().anyMatch(a -> a.agreed()
                    && a.termsCode().equals(terms.termsCode()) && a.version() == terms.version());
            if (isAgreed) {
                agreed.add(terms);
            } else if (terms.required()) {
                throw new BusinessException(ErrorCode.REQUIRED_TERMS_NOT_AGREED);
            }
        }
        return agreed;
    }
}
