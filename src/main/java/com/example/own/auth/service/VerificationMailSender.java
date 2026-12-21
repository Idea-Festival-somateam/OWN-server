package com.example.own.auth.service;

import com.example.own.auth.domain.EmailCodePolicy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

/** 인증코드 메일을 SMTP로 보낸다. 서버 주소와 계정은 환경 변수로 받는다 (application.properties의 spring.mail). */
@Component
public class VerificationMailSender {

    private final JavaMailSender mailSender;
    private final String from;

    public VerificationMailSender(JavaMailSender mailSender, @Value("${own.mail.from}") String from) {
        this.mailSender = mailSender;
        this.from = from;
    }

    public void sendCode(String email, String code) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(email);
        message.setSubject("[OWN] 이메일 인증코드");
        message.setText("""
                OWN 이메일 인증코드예요.

                %s

                %d분 안에 앱에 입력해 주세요.
                직접 요청하지 않았다면 이 메일은 무시해 주세요.
                """.formatted(code, EmailCodePolicy.CODE_TTL.toMinutes()));
        mailSender.send(message);
    }
}
