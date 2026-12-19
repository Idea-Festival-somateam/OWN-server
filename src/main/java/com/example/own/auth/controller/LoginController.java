package com.example.own.auth.controller;

import com.example.own.auth.dto.LoginRequest;
import com.example.own.auth.dto.LoginResponse;
import com.example.own.auth.service.LoginService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** 로그인 (contracts/api/01-auth.md). */
@RestController
public class LoginController {

    private final LoginService service;

    public LoginController(LoginService service) {
        this.service = service;
    }

    /** 프록시 뒤에서도 getRemoteAddr()가 사용자 IP를 준다 (application.properties의 server.forward-headers-strategy). */
    @PostMapping("/v1/auth/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest) {
        return service.login(request, httpRequest.getRemoteAddr());
    }
}
