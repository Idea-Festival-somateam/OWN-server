package com.example.own.auth.controller;

import com.example.own.auth.dto.LoginResponse;
import com.example.own.auth.dto.SignupRequest;
import com.example.own.auth.service.SignupService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 회원가입 (contracts/api/01-auth.md). */
@RestController
public class SignupController {

    private final SignupService service;

    public SignupController(SignupService service) {
        this.service = service;
    }

    @PostMapping("/v1/auth/signup")
    @ResponseStatus(HttpStatus.CREATED)
    public LoginResponse signUp(@Valid @RequestBody SignupRequest request) {
        return service.signUp(request);
    }
}
