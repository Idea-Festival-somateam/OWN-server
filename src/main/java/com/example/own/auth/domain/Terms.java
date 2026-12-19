package com.example.own.auth.domain;

/**
 * 가입 약관 하나. 필드 이름은 GET /v1/terms 응답과 같다 (contracts/api/01-auth.md).
 *
 * @param version 약관 내용이 바뀌면 올린다. 동의 기록에 같이 남긴다 (FR-AUTH-08)
 * @param url     약관 전문이 있는 주소
 */
public record Terms(String termsCode, int version, String title, boolean required, String url) {
}
