package com.example.own.attendance.dto;

import jakarta.validation.constraints.NotBlank;

public record CheckInRequest(@NotBlank String token) {
}
