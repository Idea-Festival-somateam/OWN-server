package com.example.own.attendance.dto;

import jakarta.validation.constraints.NotNull;

/** PUT /v1/posts/{postId}/attendance/deputy 요청. userId는 대리인이 될 사람이다. */
public record AttendanceDeputyRequest(@NotNull Long userId) {
}
