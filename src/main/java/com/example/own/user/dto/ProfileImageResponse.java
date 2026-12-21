package com.example.own.user.dto;

/** 프로필 사진 올리기 응답 (contracts/api/02-profile.md의 POST /v1/me/profile-image). */
public record ProfileImageResponse(String profileImageUrl) {
}
