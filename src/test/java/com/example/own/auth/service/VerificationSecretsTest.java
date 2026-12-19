package com.example.own.auth.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class VerificationSecretsTest {

    private final VerificationSecrets secrets = new VerificationSecrets();

    @Test
    void 인증코드는_항상_숫자_6자리다() {
        for (int i = 0; i < 1_000; i++) {
            assertThat(secrets.newCode()).matches("[0-9]{6}");
        }
    }

    @Test
    void 인증_토큰은_evt로_시작하고_겹치지_않는다() {
        Set<String> tokens = new HashSet<>();
        for (int i = 0; i < 1_000; i++) {
            tokens.add(secrets.newVerificationToken());
        }
        assertThat(tokens).hasSize(1_000).allMatch(token -> token.matches("evt_[A-Za-z0-9_-]{43}"));
    }
}
