package com.example.own.global.config;

import com.example.own.global.error.ErrorCode;
import com.example.own.global.security.OwnBearerTokenResolver;
import com.example.own.global.security.SecurityErrorWriter;
import com.example.own.global.security.TokenAuthenticationEntryPoint;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.web.SecurityFilterChain;

/**
 * 어떤 API를 로그인 없이 쓸 수 있는지 정한다. 기준은 docs/contracts/api 각 페이지의 '권한' 열이다.
 *
 * 로그인은 Authorization: Bearer {accessToken}로 확인한다 (docs/contracts/jwt.md). 토큰은 헤더로만 받는다 (OwnBearerTokenResolver).
 * 01-auth의 공개 API(가입, 로그인, 재발급 등)는 Access 토큰 헤더를 무시한다.
 * 그 밖의 공개 API에 틀리거나 만료된 토큰이 오면 지금은 401이다. 계약에 정해지지 않은 부분이라 팀 결정을 기다린다.
 *
 * 내부 API용 X-Internal-Token 필터는 아직 없다. 만들 때는 이 체인에 필터만 더하지 말고,
 * securityMatcher("/internal/**")를 건 SecurityFilterChain을 따로 만들어 @Order로 앞에 둔다.
 * 그래야 Bearer 인증이 내부 API에 섞이지 않는다.
 */
@Configuration
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, JwtDecoder jwtDecoder,
                                           TokenAuthenticationEntryPoint entryPoint) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        // 01-auth: 공개
                        .requestMatchers(HttpMethod.POST,
                                "/v1/auth/email-codes", "/v1/auth/email-codes/verify",
                                "/v1/auth/signup", "/v1/auth/login", "/v1/auth/reissue").permitAll()
                        .requestMatchers(HttpMethod.GET,
                                "/v1/auth/nicknames/availability", "/v1/terms").permitAll()
                        // 02-profile: 공개
                        .requestMatchers(HttpMethod.GET,
                                "/v1/sports", "/v1/regions",
                                "/v1/users/{userId}", "/v1/users/{userId}/hosted-posts").permitAll()
                        // 03-posts: 팔로잉 모집글은 회원만이라 공개 규칙보다 먼저 둔다
                        .requestMatchers(HttpMethod.GET, "/v1/posts/following").authenticated()
                        .requestMatchers(HttpMethod.GET,
                                "/v1/posts", "/v1/posts/popular",
                                "/v1/posts/{postId}", "/v1/posts/{postId}/participants").permitAll()
                        // 07-server-to-server: Nest 전용. X-Internal-Token 필터를 만들기 전까지 막아 둔다
                        .requestMatchers("/internal/**").denyAll()
                        .requestMatchers("/error").permitAll()
                        .anyRequest().authenticated())
                .oauth2ResourceServer(resource -> resource
                        .bearerTokenResolver(new OwnBearerTokenResolver())
                        .jwt(jwt -> jwt.decoder(jwtDecoder))
                        .authenticationEntryPoint(entryPoint)
                        .accessDeniedHandler((request, response, e) ->
                                SecurityErrorWriter.write(response, ErrorCode.FORBIDDEN)))
                .exceptionHandling(handling -> handling
                        .authenticationEntryPoint(entryPoint)
                        .accessDeniedHandler((request, response, e) ->
                                SecurityErrorWriter.write(response, ErrorCode.FORBIDDEN)));
        return http.build();
    }

}
