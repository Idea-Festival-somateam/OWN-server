package com.example.own.auth.service;

import com.example.own.auth.domain.SignupPolicy;
import com.example.own.auth.dto.LoginResponse;
import com.example.own.auth.dto.SignupRequest;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.user.domain.Nicknames;
import com.example.own.user.domain.User;
import com.example.own.user.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/** 회원가입 (PRD FR-AUTH-01, BR-13). 가입하면 바로 로그인된다. */
@Service
public class SignupService {

    private final UserRepository userRepository;
    private final UserRegistrar registrar;
    private final PasswordEncoder passwordEncoder;
    private final LoginTokenIssuer tokenIssuer;
    private final Clock clock;

    public SignupService(UserRepository userRepository, UserRegistrar registrar,
                         PasswordEncoder passwordEncoder, LoginTokenIssuer tokenIssuer,
                         Clock clock) {
        this.userRepository = userRepository;
        this.registrar = registrar;
        this.passwordEncoder = passwordEncoder;
        this.tokenIssuer = tokenIssuer;
        this.clock = clock;
    }

    public LoginResponse signUp(SignupRequest request) {
        Instant now = clock.instant();
        if (!SignupPolicy.isValidPassword(request.password())) {
            throw new BusinessException(ErrorCode.PASSWORD_POLICY_VIOLATION);
        }
        if (userRepository.existsByNicknameKey(Nicknames.key(request.nickname()))) {
            throw new BusinessException(ErrorCode.NICKNAME_DUPLICATED);
        }
        User user = registrar.register(User.signUp(passwordEncoder.encode(request.password()), request.nickname(), now));
        // 관심 종목과 활동 지역은 가입한 뒤에 설정하므로 항상 false다
        return LoginResponse.of(tokenIssuer.issue(user.getId()), user, false);
    }
}
