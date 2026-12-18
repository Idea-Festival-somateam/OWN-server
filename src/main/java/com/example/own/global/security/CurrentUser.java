package com.example.own.global.security;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 컨트롤러 파라미터에 붙이면 Access 토큰의 사용자 ID(sub)를 넣어 준다. 타입은 Long 또는 long.
 * 사용자는 항상 이것으로 꺼낸다. 요청 본문·쿼리의 사용자 ID를 믿지 않는다 (CLAUDE.md 3번).
 *
 * <pre>
 * &#64;GetMapping("/v1/me")
 * MeResponse me(&#64;CurrentUser Long userId) { ... }
 * </pre>
 *
 * 로그인하지 않은 요청이면 UNAUTHORIZED. 공개 API에서 비회원도 받으려면 required = false로 두고 null을 처리한다.
 */
@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface CurrentUser {

    boolean required() default true;
}
