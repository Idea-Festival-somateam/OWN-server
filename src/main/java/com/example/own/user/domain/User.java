package com.example.own.user.domain;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.hibernate.annotations.DynamicUpdate;

/**
 * 회원과 프로필 (PRD BR-13, BR-14, BR-16~19a).
 * 활동 지역, 관심 종목, 선호 시간은 고른 순서대로 저장하고 그 순서로 돌려준다 (display_order).
 * 세 목록은 지연 로딩이라 트랜잭션 안에서 읽는다 (open-in-view가 꺼져 있다).
 * <p>
 * 바뀐 칸만 UPDATE한다 (@DynamicUpdate). 모든 칸을 다시 쓰면, 닉네임을 바꾸는 사이에 따로 저장된
 * 프로필 사진 주소나 공개 설정을 처음 읽은 옛 값으로 되돌린다.
 */
@Entity
@DynamicUpdate
@Table(name = "users", uniqueConstraints = {
        @UniqueConstraint(name = User.UNIQUE_EMAIL, columnNames = "email"),
        @UniqueConstraint(name = User.UNIQUE_NICKNAME, columnNames = "nickname_key")
})
public class User {

    public static final String UNIQUE_EMAIL = "uk_users_email";
    public static final String UNIQUE_NICKNAME = "uk_users_nickname_key";

    /** 자기소개 최대 길이 (contracts/api/02-profile.md) */
    public static final int BIO_MAX_LENGTH = 150;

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

    /** 자기소개. 정하지 않았으면 null */
    @Column(length = BIO_MAX_LENGTH)
    private String bio;

    /** 활동 지역 (BR-17) */
    @ElementCollection
    @CollectionTable(name = "user_regions", joinColumns = @JoinColumn(name = "user_id"))
    @OrderColumn(name = "display_order")
    @Enumerated(EnumType.STRING)
    @Column(name = "region", nullable = false, length = 20)
    private List<Region> regions = new ArrayList<>();

    /** 관심 종목과 종목별 운동 수준 (BR-18, BR-19) */
    @ElementCollection
    @CollectionTable(name = "user_sports", joinColumns = @JoinColumn(name = "user_id"))
    @OrderColumn(name = "display_order")
    private List<SportPreference> sports = new ArrayList<>();

    /** 선호 시간 조합 (BR-19a) */
    @ElementCollection
    @CollectionTable(name = "user_preferred_times", joinColumns = @JoinColumn(name = "user_id"))
    @OrderColumn(name = "display_order")
    @Enumerated(EnumType.STRING)
    @Column(name = "preferred_time", nullable = false, length = 20)
    private List<PreferredTime> preferredTimes = new ArrayList<>();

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

    /**
     * 닉네임을 바꾼다. 형식 검사(Nicknames.PATTERN)와 중복 확인은 부르는 쪽에서 한다.
     * 영문 대소문자만 바꾸는 것도 된다 (중복 비교 값은 그대로다).
     */
    public void changeNickname(String nickname) {
        this.nickname = nickname;
        this.nicknameKey = Nicknames.key(nickname);
    }

    /** @param bio 새 자기소개. null이면 지운다. 길이 검사는 부르는 쪽에서 한다. */
    public void changeBio(String bio) {
        this.bio = bio;
    }

    /** 공개 설정을 바꾼다 (PRD BR-16). null인 값은 그대로 둔다. */
    public void changeVisibility(Boolean genderPublic, Boolean agePublic, Boolean regionPublic) {
        if (genderPublic != null) {
            this.genderPublic = genderPublic;
        }
        if (agePublic != null) {
            this.agePublic = agePublic;
        }
        if (regionPublic != null) {
            this.regionPublic = regionPublic;
        }
    }

    /**
     * 활동 지역, 관심 종목, 선호 시간을 통째로 바꾼다 (PUT /v1/me/preferences). 넘긴 순서대로 저장한다.
     * 중복·sportOther 규칙 검사는 부르는 쪽(PreferencesService)에서 한다.
     */
    public void replacePreferences(List<Region> regions, List<SportPreference> sports,
                                   List<PreferredTime> preferredTimes) {
        this.regions.clear();
        this.regions.addAll(regions);
        this.sports.clear();
        this.sports.addAll(sports);
        this.preferredTimes.clear();
        this.preferredTimes.addAll(preferredTimes);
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

    public String getBio() {
        return bio;
    }

    public List<Region> getRegions() {
        return Collections.unmodifiableList(regions);
    }

    public List<SportPreference> getSports() {
        return Collections.unmodifiableList(sports);
    }

    public List<PreferredTime> getPreferredTimes() {
        return Collections.unmodifiableList(preferredTimes);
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
