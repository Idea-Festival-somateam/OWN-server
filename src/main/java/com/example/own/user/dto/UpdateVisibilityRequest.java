package com.example.own.user.dto;

/**
 * 공개 설정 변경 요청 (contracts/api/02-profile.md의 PATCH /v1/me/visibility, PRD BR-16).
 * 보낸 필드만 바뀐다. null이거나 없는 필드는 그대로 둔다.
 */
public record UpdateVisibilityRequest(Boolean genderPublic, Boolean agePublic, Boolean regionPublic) {
}
