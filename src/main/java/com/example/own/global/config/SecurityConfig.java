package com.example.own.global.config;

import com.example.own.global.error.ErrorCode;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

/**
 * 어떤 API를 로그인 없이 쓸 수 있는지 정한다. 기준은 docs/contracts/api 각 페이지의 '권한' 열이다.
 * JWT 검증 필터와 내부 API용 X-Internal-Token 필터는 아직 없다. 만들면 여기에 붙인다.
 */
@Configuration
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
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
                .exceptionHandling(handling -> handling
                        .authenticationEntryPoint((request, response, e) ->
                                writeError(response, ErrorCode.UNAUTHORIZED))
                        .accessDeniedHandler((request, response, e) ->
                                writeError(response, ErrorCode.FORBIDDEN)));
        return http.build();
    }

    /**
     * 필터 단계에서 나는 401·403은 컨트롤러 밖이라 GlobalExceptionHandler가 못 잡는다.
     * 그래서 공통 에러 형식을 여기서 직접 쓴다. 코드와 문구는 ErrorCode 값이라 따옴표가 없다.
     */
    private static void writeError(HttpServletResponse response, ErrorCode code) throws IOException {
        response.setStatus(code.status());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(
                "{\"code\":\"" + code.name() + "\",\"message\":\"" + code.message() + "\",\"details\":[]}");
    }
}
