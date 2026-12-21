package com.example.own.auth.controller;

import com.example.own.auth.dto.NicknameAvailabilityResponse;
import com.example.own.auth.service.NicknameAvailabilityService;
import com.example.own.user.domain.Nicknames;
import jakarta.validation.constraints.Pattern;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 닉네임 중복 확인 (contracts/api/01-auth.md). */
@RestController
public class NicknameController {

    private final NicknameAvailabilityService service;

    public NicknameController(NicknameAvailabilityService service) {
        this.service = service;
    }

    @GetMapping("/v1/auth/nicknames/availability")
    public NicknameAvailabilityResponse availability(
            @RequestParam @Pattern(regexp = Nicknames.PATTERN) String nickname) {
        return new NicknameAvailabilityResponse(service.isAvailable(nickname));
    }
}
