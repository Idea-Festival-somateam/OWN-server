package com.example.own.global.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import java.lang.reflect.Method;
import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

class CurrentUserArgumentResolverTest {

    private final CurrentUserArgumentResolver resolver = new CurrentUserArgumentResolver();

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void CurrentUser가_붙은_Long_long_파라미터만_다룬다() throws Exception {
        assertThat(resolver.supportsParameter(param("required", 0))).isTrue();
        assertThat(resolver.supportsParameter(param("primitive", 0))).isTrue();
        assertThat(resolver.supportsParameter(param("noAnnotation", 0))).isFalse();
        assertThat(resolver.supportsParameter(param("wrongType", 0))).isFalse();
    }

    @Test
    void 토큰의_sub를_사용자_ID로_준다() throws Exception {
        login("7");

        assertThat(resolver.resolveArgument(param("required", 0), null, null, null)).isEqualTo(7L);
        assertThat(resolver.resolveArgument(param("optional", 0), null, null, null)).isEqualTo(7L);
    }

    @Test
    void 비회원이면_필수는_UNAUTHORIZED_선택은_null() throws Exception {
        assertThatThrownBy(() -> resolver.resolveArgument(param("required", 0), null, null, null))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.UNAUTHORIZED));
        assertThat(resolver.resolveArgument(param("optional", 0), null, null, null)).isNull();
    }

    @Test
    void 선택이어도_long_원시_타입은_null을_줄_수_없어서_UNAUTHORIZED() throws Exception {
        assertThatThrownBy(() -> resolver.resolveArgument(param("optionalPrimitive", 0), null, null, null))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void JWT가_아닌_인증은_사용자로_보지_않는다() throws Exception {
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken("7", null));

        assertThatThrownBy(() -> resolver.resolveArgument(param("required", 0), null, null, null))
                .isInstanceOf(BusinessException.class);
    }

    private static void login(String sub) {
        Jwt jwt = Jwt.withTokenValue("t").header("alg", "RS256").subject(sub)
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60)).build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    }

    private static MethodParameter param(String method, int index) throws NoSuchMethodException {
        for (Method m : Handlers.class.getDeclaredMethods()) {
            if (m.getName().equals(method)) {
                return new MethodParameter(m, index);
            }
        }
        throw new NoSuchMethodException(method);
    }

    @SuppressWarnings("unused")
    static class Handlers {
        void required(@CurrentUser Long userId) { }
        void primitive(@CurrentUser long userId) { }
        void optional(@CurrentUser(required = false) Long userId) { }
        void optionalPrimitive(@CurrentUser(required = false) long userId) { }
        void noAnnotation(Long userId) { }
        void wrongType(@CurrentUser String userId) { }
    }
}
