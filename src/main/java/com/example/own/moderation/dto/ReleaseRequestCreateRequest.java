package com.example.own.moderation.dto;

import com.example.own.moderation.domain.TimeoutReleaseRequest;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

/** POST /v1/clubs/{clubId}/timeout-release-requests. 글자 수는 앞뒤 공백을 뺀 뒤 센다. */
public record ReleaseRequestCreateRequest(
        @NotEmpty @Size(max = TimeoutReleaseRequest.MESSAGE_MAX) String message) {

    public ReleaseRequestCreateRequest {
        message = message == null ? null : message.strip();
    }
}
