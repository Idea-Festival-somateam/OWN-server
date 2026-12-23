package com.example.own.moderation.dto;

import com.example.own.moderation.domain.ReleaseRequestStatus;

/** 풀기와 그대로의 결과 */
public record ReleaseDecisionResponse(long requestId, ReleaseRequestStatus status) {
}
