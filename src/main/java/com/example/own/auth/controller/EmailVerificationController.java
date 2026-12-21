package com.example.own.auth.controller;

import com.example.own.auth.dto.EmailCodeRequest;
import com.example.own.auth.dto.EmailCodeResponse;
import com.example.own.auth.dto.EmailCodeVerifyRequest;
import com.example.own.auth.dto.EmailCodeVerifyResponse;
import com.example.own.auth.service.EmailVerificationService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 이메일 인증코드 발송·확인 (contracts/api/01-auth.md). */
@RestController
@RequestMapping("/v1/auth/email-codes")
public class EmailVerificationController {

    private final EmailVerificationService service;

    public EmailVerificationController(EmailVerificationService service) {
        this.service = service;
    }

    @PostMapping
    public EmailCodeResponse send(@Valid @RequestBody EmailCodeRequest request) {
        return service.sendCode(request.email());
    }

    @PostMapping("/verify")
    public EmailCodeVerifyResponse verify(@Valid @RequestBody EmailCodeVerifyRequest request) {
        return service.verifyCode(request.email(), request.code());
    }
}
