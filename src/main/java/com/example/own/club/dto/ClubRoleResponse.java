package com.example.own.club.dto;

import com.example.own.club.domain.ClubRole;

/** 운영진 지정·해제의 응답 */
public record ClubRoleResponse(long userId, ClubRole role) {
}
