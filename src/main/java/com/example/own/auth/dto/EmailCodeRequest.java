package com.example.own.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** @param email 최대 길이는 users.email 컬럼과 같다 */
public record EmailCodeRequest(@NotBlank @Email @Size(max = 255) String email) {
}
