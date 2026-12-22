package com.example.own.internal.security;

import com.example.own.global.error.ErrorCode;
import com.example.own.global.security.SecurityErrorWriter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;

/**
 * Nest가 부르는 내부 API(/internal/**)의 보안 체인. 앱용 체인(SecurityConfig)보다 먼저 맞춰 보고,
 * Bearer(JWT) 인증은 넣지 않는다. 그래서 사용자 Access 토큰으로는 내부 API를 부를 수 없다.
 */
@Configuration
@EnableConfigurationProperties(InternalApiProperties.class)
public class InternalSecurityConfig {

    private static final Logger log = LoggerFactory.getLogger(InternalSecurityConfig.class);

    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE)
    SecurityFilterChain internalFilterChain(HttpSecurity http, InternalApiProperties properties) throws Exception {
        if (!properties.tokenConfigured()) {
            log.warn("INTERNAL_API_TOKEN이 설정되지 않아 /internal/** 요청을 모두 401로 막는다");
        }
        http
                .securityMatcher("/internal/**")
                .csrf(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .anonymous(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .addFilterBefore(new InternalTokenFilter(properties), AnonymousAuthenticationFilter.class)
                .authorizeHttpRequests(auth -> auth.anyRequest().hasAuthority(InternalTokenFilter.AUTHORITY))
                .exceptionHandling(handling -> handling
                        .authenticationEntryPoint((request, response, e) ->
                                SecurityErrorWriter.write(response, ErrorCode.UNAUTHORIZED))
                        .accessDeniedHandler((request, response, e) ->
                                SecurityErrorWriter.write(response, ErrorCode.UNAUTHORIZED)));
        return http.build();
    }
}
