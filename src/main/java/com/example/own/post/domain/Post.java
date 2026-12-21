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

    /** 제목과 설명을 바꾼다. 값이 null이면 그대로 둔다. */
    public void editContent(String title, String description) {
        if (title != null) {
            this.title = title;
        }
        if (description != null) {
            this.description = description;
        }
    }

    /**
     * 참가 조건을 통째로 바꾼다. 이미 확정된 참가자는 그대로 두고 새로 신청하는 사람부터 적용된다 (BR-02).
     */
    public void changeConditions(PostConditions conditions) {
        this.levelMin = conditions.levelMin();
        this.levelMax = conditions.levelMax();
        this.requiredGender = conditions.gender();
        this.ageMin = conditions.ageMin();
        this.ageMax = conditions.ageMax();
    }

    public void replaceImages(List<String> imageUrls) {
        this.imageUrls.clear();
        this.imageUrls.addAll(imageUrls);
    }

    /**
     * 정원을 바꾸고 PRD 6장 전이표대로 상태를 맞춘다. 확정 인원 이상인지는 호출하는 쪽이 {@link PostPolicy}로 먼저 확인한다.
     * <ul>
     *   <li>모집 중이고 정원 = 확정 인원이면 모집 완료(정원)</li>
     *   <li>모집 완료(정원)이고 자리가 남고 마감 시간 전이면 모집 중</li>
     * </ul>
     * 그 밖의 상태(모집 완료(마감), 취소, 종료)는 정원만 바뀐다.
     */
    public void changeCapacity(int newCapacity, Instant now) {
        this.capacity = newCapacity;
        if (status == PostStatus.OPEN && confirmedCount == capacity) {
            status = PostStatus.CLOSED;
            closedReason = ClosedReason.CAPACITY;
        } else if (status == PostStatus.CLOSED && closedReason == ClosedReason.CAPACITY
                && confirmedCount < capacity && now.isBefore(deadlineAt)) {
            status = PostStatus.OPEN;
            closedReason = null;
        }
    }

    /** 일정 변경으로 바뀔 마감 시간. 작성자가 비우면(null) 시작 시간이다 (BR-04). */
    public static Instant effectiveDeadline(Instant startAt, Instant deadlineAt) {
        return deadlineAt != null ? deadlineAt : startAt;
    }

    /**
     * 작성자에게 재모집 여부를 물어야 하는 일정 변경인가 (BR-05).
     * 마감 때문에 닫힌 글(모집 완료(마감))의 마감 시간이 다시 미래가 되고 자리가 남는 경우다.
     */
    public boolean needsReopenDecision(Instant newDeadlineAt, Instant now) {
        return status == PostStatus.CLOSED && closedReason == ClosedReason.DEADLINE
                && now.isBefore(newDeadlineAt) && confirmedCount < capacity;
    }

    /**
     * 일정과 장소를 바꾸고 PRD 6장 전이표대로 상태를 맞춘다. 규칙 검증은 호출하는 쪽이 {@link PostPolicy}로 먼저 끝낸다.
     * <ul>
     *   <li>모집 중이고 새 마감 시간이 이미 지났으면 모집 완료(마감)</li>
     *   <li>모집 완료(마감)이고 마감이 다시 미래가 되고 자리가 남으면, 작성자가 재모집을 고른 경우에만 모집 중</li>
     * </ul>
     * 그 밖의 상태는 일정만 바뀐다 (전이표에 없는 전이는 만들지 않는다).
     *
     * @param deadlineAt 작성자가 정한 마감 시간. 비우면(null) 시작 시간에 마감된다
     * @param reopen     재모집 여부. {@link #needsReopenDecision}이 참일 때만 쓴다
     * @return 모집 중으로 다시 열렸으면 true
     */
    public boolean changeSchedule(Instant startAt, Instant endAt, Instant deadlineAt, Region region, String place,
                                  Boolean reopen, Instant now) {
        boolean decide = needsReopenDecision(effectiveDeadline(startAt, deadlineAt), now);
        this.startAt = startAt;
        this.endAt = endAt;
        this.deadlineCustom = deadlineAt != null;
        this.deadlineAt = effectiveDeadline(startAt, deadlineAt);
        this.region = region;
        this.place = place;

        if (status == PostStatus.OPEN && !now.isBefore(this.deadlineAt)) {
            status = PostStatus.CLOSED;
            closedReason = ClosedReason.DEADLINE;
            return false;
        }
        if (decide && Boolean.TRUE.equals(reopen)) {
            status = PostStatus.OPEN;
            closedReason = null;
            return true;
        }
        return false;
    }

    /** 작성자 말고 확정된 참가자가 있는가. 확정 인원에는 작성자 1명이 처음부터 들어 있다 (BR-01). */
    public boolean hasParticipants() {
        return confirmedCount > 1;
    }

    /** 모임이 시작했는가 (삭제·모집 취소는 시작 전까지만 된다, BR-07). 시작 시간 정각부터 시작한 것으로 본다. */
    public boolean hasStarted(Instant now) {
        return !now.isBefore(startAt);
    }

    /**
     * 작성자 취소. 모집 중이거나 모집 완료일 때만 모집 취소가 된다 (PRD 6장). 모집 취소에서는 어디로도 갈 수 없다.
     * 참가자와 시작 시간 확인은 호출하는 쪽이 먼저 끝낸다.
     */
    public void cancel() {
        if (status != PostStatus.OPEN && status != PostStatus.CLOSED) {
            throw new IllegalStateException("모집 중이거나 모집 완료인 글만 취소할 수 있다: " + status);
        }
        status = PostStatus.CANCELLED;
        closedReason = null;
    }

    /**
     * 마감 시간이 지난 모집 중인 글을 모집 완료(마감)로 바꾼다 (PRD 6장: 모집 중 + 마감 시간 도달).
     * 정원으로 닫힌 글이나 이미 닫힌 글은 바꾸지 않는다 (전이표에 없다).
     *
     * @return 바뀌었으면 true
     */
    public boolean autoClose(Instant now) {
        if (status == PostStatus.OPEN && !now.isBefore(deadlineAt)) {
            status = PostStatus.CLOSED;
            closedReason = ClosedReason.DEADLINE;
            return true;
        }
        return false;
    }

    /**
     * 종료 시간이 지난 모집 중·모집 완료 글을 종료로 바꾼다 (PRD 6장: 모집 완료 + 종료 시간 도달, 모집 중 + 종료 시간 도달).
     * 모집 취소와 이미 종료된 글은 바꾸지 않는다. 닫힌 사유는 모집 완료일 때만 있으므로 지운다.
     *
     * @return 바뀌었으면 true
     */
    public boolean autoEnd(Instant now) {
        if ((status == PostStatus.OPEN || status == PostStatus.CLOSED) && !now.isBefore(endAt)) {
            status = PostStatus.ENDED;
            closedReason = null;
            return true;
        }
        return false;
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
