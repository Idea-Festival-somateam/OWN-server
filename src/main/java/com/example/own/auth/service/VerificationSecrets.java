package com.example.own.auth.service;

import com.example.own.auth.domain.EmailCodePolicy;
import java.security.SecureRandom;
import java.util.Base64;
import org.springframework.stereotype.Component;

/** 인증코드와 인증 토큰을 추측할 수 없는 난수로 만든다. 만든 값은 로그에 남기지 않는다. */
@Component
public class VerificationSecrets {

    private static final int TOKEN_BYTES = 32;

    private final SecureRandom random = new SecureRandom();

    /** 000000~999999. 앞자리 0도 그대로 둔다. */
    public String newCode() {
        int bound = (int) Math.pow(10, EmailCodePolicy.CODE_LENGTH);
        return String.format("%0" + EmailCodePolicy.CODE_LENGTH + "d", random.nextInt(bound));
    }

    public String newVerificationToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        random.nextBytes(bytes);
        return "evt_" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
