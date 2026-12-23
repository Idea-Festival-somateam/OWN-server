package com.example.own.attendance.dto;

import com.example.own.attendance.domain.AttendanceStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/** PUT /v1/posts/{postId}/attendance 요청. 경기 참가자 전원을 보낸다. userId는 대상이고, 요청한 사람은 토큰에서 꺼낸다. */
public record AttendanceRecordRequest(@NotNull List<@NotNull @Valid Item> records) {

    public record Item(@NotNull Long userId, @NotNull AttendanceStatus status) {
    }
}
