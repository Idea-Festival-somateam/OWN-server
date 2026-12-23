package com.example.own.global.config;

import com.example.own.global.error.ErrorCode;
import com.example.own.global.security.OwnBearerTokenResolver;
import com.example.own.global.security.SecurityErrorWriter;
import com.example.own.global.security.TokenAuthenticationEntryPoint;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;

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
                                           TokenAuthenticationEntryPoint entryPoint,
                                           @Value("${own.cors.allowed-origins:}") List<String> allowedOrigins) throws Exception {
        http
                // 토큰을 검사하기 전에 브라우저의 사전 요청(OPTIONS)에 답한다. 사전 요청에는 토큰이 없다
                .cors(cors -> cors.configurationSource(corsSource(allowedOrigins)))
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
                        // 13-video-grade: 동작 목록만 공개
                        .requestMatchers(HttpMethod.GET, "/v1/ai/video-motions").permitAll()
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

    /**
     * 웹 브라우저로 띄운 앱의 주소만 허용한다. 휴대폰 앱은 CORS와 상관없다.
     * 목록에 없는 주소에는 허용 헤더만 주지 않고 요청은 그대로 처리한다. 여기서 403으로 막으면
     * HTTPS 프록시 뒤의 Swagger UI처럼 같은 주소인데 달라 보이는 요청까지 막힌다.
     * 빈(bean)으로 만들지 않는다. 만들면 내부 API(/internal/**) 체인에도 저절로 붙는다.
     */
    private static CorsConfigurationSource corsSource(List<String> allowedOrigins) {
        Set<String> origins = allowedOrigins.stream()
                .map(origin -> origin.strip().replaceAll("/+$", ""))
                .filter(origin -> !origin.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(List.copyOf(origins));
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE"));
        config.setAllowedHeaders(List.of(HttpHeaders.AUTHORIZATION, HttpHeaders.CONTENT_TYPE));
        config.setMaxAge(Duration.ofHours(1));
        return request -> {
            String origin = request.getHeader(HttpHeaders.ORIGIN);
            return origin != null && origins.contains(origin) ? config : null;
        };
    }

}
