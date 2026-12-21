package com.example.own.post.domain;

import com.example.own.user.domain.Gender;
import com.example.own.user.domain.Level;
import com.example.own.user.domain.Region;
import com.example.own.user.domain.Sport;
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
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * 모집글 (PRD BR-01~04, 6장). 시각은 Instant로 두고 DB에는 UTC로 저장한다.
 * 상태는 PRD 6장 전이표대로만 바꾼다. 이 클래스의 메서드 한곳에서만 바꾸고, 전이표에 없는 전이는 만들지 않는다.
 */
@Entity
@Table(name = "posts")
public class Post {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "author_id", nullable = false, updatable = false)
    private Long authorId;

    @Column(nullable = false, length = 40)
    private String title;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Sport sport;

    /** sport가 OTHER일 때만 값이 있다 */
    @Column(name = "sport_other", length = 20)
    private String sportOther;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Region region;

    @Column(nullable = false, length = 100)
    private String place;

    @Column(name = "start_at", nullable = false)
    private Instant startAt;

    @Column(name = "end_at", nullable = false)
    private Instant endAt;

    /** 실제 마감 시간. 작성자가 비우면 startAt과 같다 (BR-04). */
    @Column(name = "deadline_at", nullable = false)
    private Instant deadlineAt;

    /** 작성자가 마감 시간을 직접 정했는지 */
    @Column(name = "deadline_custom", nullable = false)
    private boolean deadlineCustom;

    @Column(nullable = false)
    private int capacity;

    /** 작성자를 포함한 확정 인원 (BR-01). 처음에는 작성자 1명이다. */
    @Column(name = "confirmed_count", nullable = false)
    private int confirmedCount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PostStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "closed_reason", length = 20)
    private ClosedReason closedReason;

    @Enumerated(EnumType.STRING)
    @Column(name = "level_min", length = 20)
    private Level levelMin;

    @Enumerated(EnumType.STRING)
    @Column(name = "level_max", length = 20)
    private Level levelMax;

    @Enumerated(EnumType.STRING)
    @Column(name = "required_gender", length = 10)
    private Gender requiredGender;

    @Column(name = "age_min")
    private Integer ageMin;

    @Column(name = "age_max")
    private Integer ageMax;

    @Column(nullable = false, length = 1000)
    private String description;

    @ElementCollection
    @CollectionTable(name = "post_images", joinColumns = @JoinColumn(name = "post_id"))
    @OrderColumn(name = "sort_order")
    @Column(name = "image_url", nullable = false, length = 500)
    private List<String> imageUrls = new ArrayList<>();

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Post() {
    }

    /**
     * 새 모집글. 상태는 모집 중이고 확정 인원은 작성자 1명이다 (BR-01).
     * 검증은 {@link PostPolicy}에서 끝낸 값만 넘긴다.
     *
     * @param deadlineAt 작성자가 정한 마감 시간. 비우면(null) startAt에 마감된다 (BR-04)
     */
    public static Post create(long authorId, String title, Sport sport, String sportOther, Region region, String place,
                              Instant startAt, Instant endAt, Instant deadlineAt, int capacity,
                              PostConditions conditions, List<String> imageUrls, String description, Instant now) {
        Post post = new Post();
        post.authorId = authorId;
        post.title = title;
        post.sport = sport;
        post.sportOther = sport == Sport.OTHER ? sportOther : null;
        post.region = region;
        post.place = place;
        post.startAt = startAt;
        post.endAt = endAt;
        post.deadlineCustom = deadlineAt != null;
        post.deadlineAt = deadlineAt != null ? deadlineAt : startAt;
        post.capacity = capacity;
        post.confirmedCount = 1;
        post.status = PostStatus.OPEN;
        post.levelMin = conditions.levelMin();
        post.levelMax = conditions.levelMax();
        post.requiredGender = conditions.gender();
        post.ageMin = conditions.ageMin();
        post.ageMax = conditions.ageMax();
        post.description = description;
        post.imageUrls = new ArrayList<>(imageUrls);
        post.createdAt = now;
        return post;
    }

    public Long getId() {
        return id;
    }

    public Long getAuthorId() {
        return authorId;
    }

    public String getTitle() {
        return title;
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

    public String getPlace() {
        return place;
    }

    public Instant getStartAt() {
        return startAt;
    }

    public Instant getEndAt() {
        return endAt;
    }

    public Instant getDeadlineAt() {
        return deadlineAt;
    }

    public boolean isDeadlineCustom() {
        return deadlineCustom;
    }

    public int getCapacity() {
        return capacity;
    }

    public int getConfirmedCount() {
        return confirmedCount;
    }

    public PostStatus getStatus() {
        return status;
    }

    public ClosedReason getClosedReason() {
        return closedReason;
    }

    public PostConditions getConditions() {
        return new PostConditions(levelMin, levelMax, requiredGender, ageMin, ageMax);
    }

    public String getDescription() {
        return description;
    }

    public List<String> getImageUrls() {
        return List.copyOf(imageUrls);
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
