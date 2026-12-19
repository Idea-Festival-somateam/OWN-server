package com.example.own.user.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/**
 * 회원. 지금은 이메일 중복 확인(FR-AUTH-02)에 필요한 컬럼만 있다.
 * 비밀번호, 닉네임, 생년월일, 성별 등은 회원가입(FR-AUTH-01)을 만들 때 더한다.
 */
@Entity
@Table(name = "users", uniqueConstraints = @UniqueConstraint(name = "uk_users_email", columnNames = "email"))
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 소문자로 바꾼 이메일 (EmailAddresses.normalize) */
    @Column(nullable = false)
    private String email;

    protected User() {
    }

    public Long getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }
}
