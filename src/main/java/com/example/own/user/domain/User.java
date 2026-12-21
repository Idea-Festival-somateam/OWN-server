package com.example.own.user.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.time.LocalDate;

/** 회원 (PRD BR-13, BR-14, BR-16). 자기소개, 관심 종목, 활동 지역은 프로필(FR-PROF)을 만들 때 더한다. */
@Entity
@Table(name = "users", uniqueConstraints = {
        @UniqueConstraint(name = User.UNIQUE_EMAIL, columnNames = "email"),
        @UniqueConstraint(name = User.UNIQUE_NICKNAME, columnNames = "nickname_key")
})
public class User {

    public static final String UNIQUE_EMAIL = "uk_users_email";
    public static final String UNIQUE_NICKNAME = "uk_users_nickname_key";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 소문자로 바꾼 이메일 (EmailAddresses.normalize) */
    @Column(nullable = false)
    private String email;

    /** 단방향 해시. 원문은 어디에도 저장하지 않는다. */
    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    /** 화면에 보여주는 닉네임. 입력한 대소문자를 그대로 둔다. */
    @Column(nullable = false, length = Nicknames.MAX_LENGTH)
    private String nickname;

    /** 중복을 막는 닉네임 (Nicknames.key). DB의 대소문자 설정과 상관없이 같은 결과가 나오게 따로 둔다. */
    @Column(name = "nickname_key", nullable = false, length = Nicknames.MAX_LENGTH)
    private String nicknameKey;

    @Column(name = "birth_date", nullable = false)
    private LocalDate birthDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Gender gender;

    @Column(name = "profile_image_url")
    private String profileImageUrl;

    // 공개 설정의 처음 값은 모두 공개다 (PRD BR-16)
    @Column(name = "gender_public", nullable = false)
    private boolean genderPublic = true;

    @Column(name = "age_public", nullable = false)
    private boolean agePublic = true;

    @Column(name = "region_public", nullable = false)
    private boolean regionPublic = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected User() {
    }

    /** @param email 소문자로 바꾼 이메일 (EmailAddresses.normalize) */
    public static User signUp(String email, String passwordHash, String nickname, LocalDate birthDate, Gender gender,
                              Instant now) {
        User user = new User();
        user.email = email;
        user.passwordHash = passwordHash;
        user.nickname = nickname;
        user.nicknameKey = Nicknames.key(nickname);
        user.birthDate = birthDate;
        user.gender = gender;
        user.createdAt = now;
        return user;
    }

    public Long getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public String getNickname() {
        return nickname;
    }

    public LocalDate getBirthDate() {
        return birthDate;
    }

    public Gender getGender() {
        return gender;
    }

    public String getProfileImageUrl() {
        return profileImageUrl;
    }

    public boolean isGenderPublic() {
        return genderPublic;
    }

    public boolean isAgePublic() {
        return agePublic;
    }

    public boolean isRegionPublic() {
        return regionPublic;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
