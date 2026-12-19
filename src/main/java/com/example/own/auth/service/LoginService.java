package com.example.own.auth.service;

import com.example.own.auth.domain.EmailAddresses;
import com.example.own.auth.dto.LoginRequest;
import com.example.own.auth.dto.LoginResponse;
import com.example.own.auth.repository.LoginRateLimiter;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.user.domain.User;
import com.example.own.user.repository.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/** 이메일·비밀번호 로그인 (PRD FR-AUTH-03, BR-14). 이메일과 비밀번호 중 무엇이 틀렸는지 알려 주지 않는다. */
@Service
public class LoginService {

    private final LoginRateLimiter rateLimiter;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final LoginTokenIssuer tokenIssuer;

    /** 가입하지 않은 이메일일 때 대신 비교하는 값. 응답 시간으로 가입 여부를 알 수 없게 한다. */
    private final String unknownUserHash;

    public LoginService(LoginRateLimiter rateLimiter, UserRepository userRepository, PasswordEncoder passwordEncoder,
                        LoginTokenIssuer tokenIssuer) {
        this.rateLimiter = rateLimiter;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.tokenIssuer = tokenIssuer;
        this.unknownUserHash = passwordEncoder.encode("unknown-user");
    }

    public LoginResponse login(LoginRequest request, String clientIp) {
        if (!rateLimiter.tryAcquire(clientIp)) {
            throw new BusinessException(ErrorCode.RATE_LIMITED);
        }
        User user = userRepository.findByEmail(EmailAddresses.normalize(request.email())).orElse(null);
        String hash = user == null ? unknownUserHash : user.getPasswordHash();
        boolean passwordMatches = passwordEncoder.matches(request.password(), hash);
        if (user == null || !passwordMatches) {
            throw new BusinessException(ErrorCode.LOGIN_FAILED);
        }
        // 관심 종목과 활동 지역을 설정하는 기능(FR-PROF)이 아직 없어서 false다. 그 기능을 만들 때 실제 값으로 바꾼다.
        return LoginResponse.of(tokenIssuer.issue(user.getId()), user, false);
    }
}
