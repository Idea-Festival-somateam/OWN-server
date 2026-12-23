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
 * 그 밖의 공개 API도 틀리거나 만료된 토큰이면 401이다 (jwt.md '공개 API에 토큰을 보냈을 때').
 *
 * 내부 API(/internal/**)는 X-Internal-Token만 보는 별도 체인(internal.security.InternalSecurityConfig)이 먼저 맡는다.
 * 그래서 이 체인까지 오지 않고, Bearer 인증이 내부 API에 섞이지 않는다.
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
                                "/v1/auth/signup", "/v1/auth/login", "/v1/auth/reissue").permitAll()
                        .requestMatchers(HttpMethod.GET,
                                "/v1/auth/nicknames/availability").permitAll()
                        // 02-profile: 공개
                        .requestMatchers(HttpMethod.GET,
                                "/v1/sports", "/v1/regions",
                                "/v1/regions/sido", "/v1/regions/sigungu", "/v1/regions/dong",
                                "/v1/users/{userId}", "/v1/users/{userId}/hosted-posts").permitAll()
                        // 03-posts: 팔로잉 모집글은 회원만이라 공개 규칙보다 먼저 둔다
                        .requestMatchers(HttpMethod.GET, "/v1/posts/following").authenticated()
                        .requestMatchers(HttpMethod.GET,
                                "/v1/posts", "/v1/posts/popular",
                                "/v1/posts/{postId}", "/v1/posts/{postId}/participants").permitAll()
                        // 09-club: 공개. 숫자만 받아서 /v1/clubs/recommended 같은 회원용 주소가 섞이지 않게 한다
                        .requestMatchers(HttpMethod.GET, "/v1/clubs", "/v1/clubs/{clubId:\\d+}",
                                "/v1/clubs/{clubId:\\d+}/alliances").permitAll()
                        // 07-server-to-server: InternalSecurityConfig 체인이 먼저 맡는다. 혹시 여기까지 오면 막는다
                        .requestMatchers("/internal/**").denyAll()
                        // API 문서(Swagger). 문서만 보이고, 요청을 보내는 API는 각각 자기 권한을 따른다
                        .requestMatchers(HttpMethod.GET,
                                "/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs", "/v3/api-docs/**").permitAll()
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
