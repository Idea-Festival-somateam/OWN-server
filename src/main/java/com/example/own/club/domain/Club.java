package com.example.own.club.domain;

import com.example.own.user.domain.Region;
import com.example.own.user.domain.RegionConverter;
import com.example.own.user.domain.Sport;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;

/**
 * 클럽 (PRD v2 BR-31~36). 클럽장과 멤버는 {@link ClubMember}에 있다.
 *
 * <p>정보 수정과 인원 변경은 모두 이 행을 잠그고(ClubRepository.findByIdForUpdate) 한다.
 * 그래야 정원을 줄이는 순간에 가입이 들어와도 인원이 정원을 넘지 않는다 (BR-33).
 */
@Entity
@Table(name = "clubs", uniqueConstraints = @UniqueConstraint(name = Club.UNIQUE_NAME, columnNames = "name_key"))
public class Club {

    public static final String UNIQUE_NAME = "uk_clubs_name_key";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 화면에 보여주는 이름. 입력한 대소문자와 띄어쓰기를 그대로 둔다. */
    @Column(nullable = false, length = ClubNames.MAX_LENGTH)
    private String name;

    /** 중복을 막는 이름 (ClubNames.key) */
    @Column(name = "name_key", nullable = false, length = ClubNames.MAX_LENGTH)
    private String nameKey;

    /** 만든 뒤에는 바꿀 수 없다 (BR-31) */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 20)
    private Sport sport;

    /** sport가 OTHER일 때만 값이 있다 */
    @Column(name = "sport_other", updatable = false, length = ClubPolicy.SPORT_OTHER_MAX)
    private String sportOther;

    /** 시·군·구 행정 코드 5자리 (PRD BR-17) */
    @Convert(converter = RegionConverter.class)
    @Column(nullable = false, length = 5)
    private Region region;

    /** 소개. 없으면 null */
    @Column(length = ClubPolicy.DESCRIPTION_MAX_LENGTH)
    private String description;

    /** 사진 주소. 없으면 null */
    @Column(name = "image_url", length = ClubPolicy.MAX_IMAGE_URL_LENGTH)
    private String imageUrl;

    /** 클럽장을 포함한 정원 (BR-33) */
    @Column(nullable = false)
    private int capacity;

    /** 클럽장을 포함한 현재 인원. club_members의 줄 수와 같다. 처음에는 클럽장 1명이다. */
    @Column(name = "member_count", nullable = false)
    private int memberCount;

    @Enumerated(EnumType.STRING)
    @Column(name = "join_type", nullable = false, length = 20)
    private ClubJoinType joinType;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Club() {
    }

    /** 새 클럽. 인원은 클럽장 1명이다 (BR-35). 검증은 {@link ClubPolicy}에서 끝낸 값만 넘긴다. */
    public static Club create(String name, Sport sport, String sportOther, Region region, String description,
                              String imageUrl, int capacity, ClubJoinType joinType, Instant now) {
        Club club = new Club();
        club.rename(name);
        club.sport = sport;
        club.sportOther = sportOther;
        club.region = region;
        club.description = description;
        club.imageUrl = imageUrl;
        club.capacity = capacity;
        club.memberCount = 1;
        club.joinType = joinType;
        club.createdAt = now;
        return club;
    }

    public void rename(String name) {
        this.name = name;
        this.nameKey = ClubNames.key(name);
    }

    public void changeRegion(Region region) {
        this.region = region;
    }

    /** @param description 새 소개. null이면 지운다 */
    public void changeDescription(String description) {
        this.description = description;
    }

    /** @param imageUrl 새 사진 주소. null이면 지운다 */
    public void changeImage(String imageUrl) {
        this.imageUrl = imageUrl;
    }

    /** 현재 인원 이상인지는 호출하는 쪽이 {@link ClubPolicy#validateCapacityChange}로 먼저 확인한다. */
    public void changeCapacity(int capacity) {
        this.capacity = capacity;
    }

    /** '바로 가입'으로 바꿔도 대기 중인 가입 신청은 그대로 둔다 (BR-36). */
    public void changeJoinType(ClubJoinType joinType) {
        this.joinType = joinType;
    }

    public boolean isFull() {
        return memberCount >= capacity;
    }

    /** 멤버 한 명이 들어온다. 정원은 호출하는 쪽이 이 행을 잠근 뒤 {@link #isFull}로 먼저 확인한다 (BR-33). */
    public void addMember() {
        if (isFull()) {
            throw new IllegalStateException("정원이 찬 클럽에는 멤버를 더할 수 없다: clubId=" + id);
        }
        memberCount++;
    }

    /** 멤버 한 명이 나간다. 클럽장은 나갈 수 없어서 1명 아래로 내려가지 않는다 (BR-45). */
    public void removeMember() {
        if (memberCount <= 1) {
            throw new IllegalStateException("클럽장만 남은 클럽에서는 멤버를 뺄 수 없다: clubId=" + id);
        }
        memberCount--;
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getNameKey() {
        return nameKey;
    }

    public Sport getSport() {
        return sport;
    }

    public String getSportOther() {
        return sportOther;
    }

    public Region getRegion() {
        return region;
    }

    public String getDescription() {
        return description;
    }

    public String getImageUrl() {
        return imageUrl;
    }

    public int getCapacity() {
        return capacity;
    }

    public int getMemberCount() {
        return memberCount;
    }

    public ClubJoinType getJoinType() {
        return joinType;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
