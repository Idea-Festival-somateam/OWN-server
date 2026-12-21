package com.example.own.user.dto;

/** 종목·지역 목록의 항목 하나 (contracts/api/02-profile.md). code는 요청·응답에 쓰는 값, name은 화면에 보이는 이름이다. */
public record CodeNameResponse(String code, String name) {
}
