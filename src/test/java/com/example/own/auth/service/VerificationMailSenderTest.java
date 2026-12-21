package com.example.own.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.io.PrintWriter;
import java.io.StringWriter;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;

class VerificationMailSenderTest {

    @Test
    void 받는_사람에게_코드와_유효_시간을_보낸다() {
        JavaMailSender javaMailSender = mock(JavaMailSender.class);

        new VerificationMailSender(javaMailSender, "own@example.com").sendCode("user@example.com", "048291");

        ArgumentCaptor<SimpleMailMessage> sent = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(javaMailSender).send(sent.capture());
        assertThat(sent.getValue().getFrom()).isEqualTo("own@example.com");
        assertThat(sent.getValue().getTo()).containsExactly("user@example.com");
        assertThat(sent.getValue().getText()).contains("048291").contains("5분 안에");
    }

    /** 이 예외는 GlobalExceptionHandler가 로그에 남긴다 (CLAUDE.md 5번). */
    @Test
    void 메일_서버에_연결하지_못한_예외에_인증코드가_들어가지_않는다() {
        JavaMailSenderImpl unreachable = new JavaMailSenderImpl();
        unreachable.setHost("localhost");
        unreachable.setPort(1);

        MailSendException e = catchThrowableOfType(MailSendException.class,
                () -> new VerificationMailSender(unreachable, "own@example.com").sendCode("user@example.com", "048291"));

        StringWriter logged = new StringWriter();
        e.printStackTrace(new PrintWriter(logged, true));
        assertThat(logged.toString()).contains("MailSendException").doesNotContain("048291");
    }
}
