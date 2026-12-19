package com.example.own.user.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/**
 * 회원. 지금은 이메일·닉네임 중복 확인에 필요한 컬럼만 있다.
 * 비밀번호, 생년월일, 성별 등은 회원가입(FR-AUTH-01)을 만들 때 더한다.
 */
@Entity
@Table(name = "users", uniqueConstraints = {
        @UniqueConstraint(name = "uk_users_email", columnNames = "email"),
        @UniqueConstraint(name = "uk_users_nickname_key", columnNames = "nickname_key")
})
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 소문자로 바꾼 이메일 (EmailAddresses.normalize) */
    @Column(nullable = false)
    private String email;

    /** 화면에 보여주는 닉네임. 입력한 대소문자를 그대로 둔다. */
    @Column(nullable = false, length = Nicknames.MAX_LENGTH)
    private String nickname;

    /** 중복을 막는 닉네임 (Nicknames.key). DB의 대소문자 설정과 상관없이 같은 결과가 나오게 따로 둔다. */
    @Column(name = "nickname_key", nullable = false, length = Nicknames.MAX_LENGTH)
    private String nicknameKey;

    protected User() {
    }

    public Long getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getNickname() {
        return nickname;
    }
}
