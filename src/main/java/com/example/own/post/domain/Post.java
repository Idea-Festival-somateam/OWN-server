package com.example.own.post.domain;

import org.hibernate.annotations.ColumnDefault;
import com.example.own.user.domain.Gender;
import com.example.own.user.domain.Level;
import com.example.own.user.domain.Region;
import com.example.own.user.domain.RegionConverter;
import com.example.own.user.domain.Sport;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 모집글 (PRD BR-01~04, 6장). 시각은 Instant로 두고 DB에는 UTC로 저장한다.
 * 상태는 PRD 6장 전이표대로만 바꾼다. 이 클래스의 메서드 한곳에서만 바꾸고, 전이표에 없는 전이는 만들지 않는다.
 */
@Entity
@Table(name = "posts", indexes = {
        @Index(name = "idx_posts_status_start", columnList = "status, start_at"),
        @Index(name = "idx_posts_status_created", columnList = "status, created_at"),
        @Index(name = "idx_posts_status_deadline", columnList = "status, deadline_at"),
        @Index(name = "idx_posts_author_start", columnList = "author_id, start_at"),
        @Index(name = "idx_posts_club_status", columnList = "club_id, status")
})
public class Post {

    private static final Logger log = LoggerFactory.getLogger(Post.class);

    /** 마감이 이만큼 남았을 때 인원이 모자라는지 본다 (PRD v2 BR-86) */
    public static final Duration SHORTAGE_CHECK_BEFORE = Duration.ofHours(24);

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "author_id", nullable = false, updatable = false)
    private Long authorId;

    /** 클럽 모집글이면 그 클럽, 개인 모집글이면 null (PRD v2 BR-29). 바꿀 수 없다 */
    @Column(name = "club_id", updatable = false)
    private Long clubId;

    /** 클럽 모집글에만 있다 (BR-30) */
    @Enumerated(EnumType.STRING)
    @Column(name = "join_scope", updatable = false, length = 20)
    private JoinScope joinScope;

    @Column(nullable = false, length = 40)
    private String title;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Sport sport;

    /** sport가 OTHER일 때만 값이 있다 */
    @Column(name = "sport_other", length = 20)
    private String sportOther;

    /** 시·군·구 코드 5자리로 저장한다 (BR-17) */
    @Convert(converter = RegionConverter.class)
    @Column(nullable = false, length = 5)
    private Region region;

    @Column(nullable = false, length = 100)
    private String place;

    /** 장소의 좌표. QR 출석의 300m 판정에 쓴다. 좌표 없이 쓴 글은 null */
    @Column
    private Double latitude;

    @Column
    private Double longitude;

    @Column(name = "start_at", nullable = false)
    private Instant startAt;

    /** 시작 시각의 시(한국 시간, 0~23). 시간대 필터를 DB에서 바로 걸 수 있게 시작 시간과 함께 맞춰 둔다. */
    @Column(name = "start_hour", nullable = false)
    private int startHour;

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

    /** 수준 조건을 무엇과 비교하는지. 수준 조건이 없으면 SELF다 (PRD v2 BR-106) */
    @Enumerated(EnumType.STRING)
    @Column(name = "level_basis", nullable = false, length = 20)
    @ColumnDefault("'SELF'")
    private LevelBasis levelBasis = LevelBasis.SELF;

    @Enumerated(EnumType.STRING)
    @Column(name = "required_gender", length = 10)
    private Gender requiredGender;

    @Column(name = "age_min")
    private Integer ageMin;

    @Column(name = "age_max")
    private Integer ageMax;

    /** 출석률 조건 (PRD v2 BR-69). 50, 70, 90 중 하나이고 없으면 null */
    @Column(name = "attendance_rate_min")
    private Integer attendanceRateMin;

    @Column(nullable = false, length = 1000)
    private String description;

    @ElementCollection
    @CollectionTable(name = "post_images", joinColumns = @JoinColumn(name = "post_id"))
    @OrderColumn(name = "sort_order")
    @Column(name = "image_url", nullable = false, length = 500)
    private List<String> imageUrls = new ArrayList<>();

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** 인원이 모자라는지 볼 시간. 마감 24시간 전이고, 이미 봤으면 null (PRD v2 BR-86) */
    @Column(name = "shortage_check_at")
    private Instant shortageCheckAt;

    /** 인원 부족 알림을 더 보내지 않는다. 이미 보냈거나, 마감까지 24시간이 남지 않은 채로 쓴 글이다 */
    @Column(name = "shortage_done", nullable = false)
    @ColumnDefault("0")
    private boolean shortageDone;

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
        post.startHour = hourOf(startAt);
        post.endAt = endAt;
        post.deadlineCustom = deadlineAt != null;
        post.deadlineAt = deadlineAt != null ? deadlineAt : startAt;
        post.capacity = capacity;
        post.confirmedCount = 1;
        post.status = PostStatus.OPEN;
        post.levelMin = conditions.levelMin();
        post.levelMax = conditions.levelMax();
        post.levelBasis = basisOf(conditions);
        post.requiredGender = conditions.gender();
        post.ageMin = conditions.ageMin();
        post.ageMax = conditions.ageMax();
        post.attendanceRateMin = conditions.attendanceRateMin();
        post.description = description;
        post.imageUrls = new ArrayList<>(imageUrls);
        post.createdAt = now;
        Instant checkAt = post.deadlineAt.minus(SHORTAGE_CHECK_BEFORE);
        post.shortageDone = checkAt.isBefore(now);
        post.shortageCheckAt = post.shortageDone ? null : checkAt;
        return post;
    }

    private static LevelBasis basisOf(PostConditions conditions) {
        boolean noLevel = conditions.levelMin() == null && conditions.levelMax() == null;
        return noLevel ? LevelBasis.SELF : conditions.levelBasis();
    }

    /** 클럽 이름으로 쓰는 글로 만든다. 저장하기 전에만 부른다. */
    public Post forClub(long clubId, JoinScope joinScope) {
        if (id != null) {
            throw new IllegalStateException("저장한 글은 클럽 모집글로 바꿀 수 없다: postId=" + id);
        }
        this.clubId = clubId;
        this.joinScope = java.util.Objects.requireNonNull(joinScope);
        return this;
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

    /** 장소의 좌표를 둔다. 둘 중 하나라도 없으면 좌표가 없는 것으로 둔다 */
    public void locate(Double latitude, Double longitude) {
        boolean located = latitude != null && longitude != null;
        this.latitude = located ? latitude : null;
        this.longitude = located ? longitude : null;
    }

    public Double getLatitude() {
        return latitude;
    }

    public Double getLongitude() {
        return longitude;
    }

    /**
     * 참가 조건을 통째로 바꾼다. 이미 확정된 참가자는 그대로 두고 새로 신청하는 사람부터 적용된다 (BR-02).
     */
    public void changeConditions(PostConditions conditions) {
        this.levelMin = conditions.levelMin();
        this.levelMax = conditions.levelMax();
        this.levelBasis = basisOf(conditions);
        this.requiredGender = conditions.gender();
        this.ageMin = conditions.ageMin();
        this.ageMax = conditions.ageMax();
        this.attendanceRateMin = conditions.attendanceRateMin();
    }

    public void replaceImages(List<String> imageUrls) {
        this.imageUrls.clear();
        this.imageUrls.addAll(imageUrls);
    }

    private static int hourOf(Instant instant) {
        return instant.atZone(com.example.own.global.config.ClockConfig.SEOUL).getHour();
    }

    // ── 상태 변경은 아래 메서드에서만 한다. 모두 PostTransition(PRD 6.2)을 거치고, 표에 없는 전이는 거부한다. ──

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
            move(PostTransition.CAPACITY_EQUALS_CONFIRMED, now);
        } else if (status == PostStatus.CLOSED && closedReason == ClosedReason.CAPACITY
                && confirmedCount < capacity && now.isBefore(deadlineAt)) {
            move(PostTransition.CAPACITY_INCREASED_REOPEN, now);
        }
    }

    /**
     * 참가가 확정됐다. 확정 인원이 하나 늘고, 정원에 닿으면 모집 완료(정원)가 된다.
     * 모집 중인지, 마감 전인지, 정원이 남았는지는 호출하는 쪽이 {@link JoinCheck} 등으로 먼저 확인한다.
     */
    public void confirmParticipant(Instant now) {
        if (status != PostStatus.OPEN || confirmedCount >= capacity) {
            throw rejected("참가를 확정할 수 없는 글이다: status=" + status + ", confirmed=" + confirmedCount
                    + ", capacity=" + capacity);
        }
        confirmedCount++;
        if (confirmedCount == capacity) {
            move(PostTransition.CAPACITY_REACHED_BY_CONFIRM, now);
        }
    }

    /**
     * 확정 참가자가 취소했다. 확정 인원이 하나 줄고, 정원으로 닫혀 있었고 마감 전이면 모집 중으로 돌아간다.
     * 마감으로 닫힌 글(모집 완료(마감))은 참가 취소로 모집 중이 되지 않는다 (6.3).
     */
    public void cancelParticipant(Instant now) {
        if (confirmedCount <= 1) {
            throw rejected("취소할 참가자가 없다: confirmed=" + confirmedCount);
        }
        confirmedCount--;
        if (status == PostStatus.CLOSED && closedReason == ClosedReason.CAPACITY && now.isBefore(deadlineAt)) {
            move(PostTransition.PARTICIPANT_CANCELLED_REOPEN, now);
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
        planShortageCheck(effectiveDeadline(startAt, deadlineAt));
        this.startAt = startAt;
        this.startHour = hourOf(startAt);
        this.endAt = endAt;
        this.deadlineCustom = deadlineAt != null;
        this.deadlineAt = effectiveDeadline(startAt, deadlineAt);
        this.region = region;
        this.place = place;

        if (status == PostStatus.OPEN && !now.isBefore(this.deadlineAt)) {
            move(PostTransition.SCHEDULE_DEADLINE_PASSED, now);
            return false;
        }
        if (decide && Boolean.TRUE.equals(reopen)) {
            move(PostTransition.SCHEDULE_REOPEN, now);
            return true;
        }
        return false;
    }

    /** 마감이 바뀌면 인원 부족을 볼 시간도 바뀐다. 이미 알린 글은 다시 보지 않는다. */
    private void planShortageCheck(Instant newDeadlineAt) {
        if (!shortageDone && !newDeadlineAt.equals(deadlineAt)) {
            shortageCheckAt = newDeadlineAt.minus(SHORTAGE_CHECK_BEFORE);
        }
    }

    /**
     * 마감 24시간 전이 됐으면 인원이 모자라는지 한 번 본다 (PRD v2 BR-86).
     *
     * @return 확정 인원이 정원의 절반보다 적어서 알려야 하면 true. 글 하나에 한 번만 true다
     */
    public boolean checkShortage(Instant now) {
        if (shortageDone || shortageCheckAt == null || now.isBefore(shortageCheckAt)) {
            return false;
        }
        shortageCheckAt = null;
        shortageDone = status == PostStatus.OPEN && now.isBefore(deadlineAt) && confirmedCount * 2 < capacity;
        return shortageDone;
    }

    /**
     * 마감만 미룰 수 있는 글인가 (PRD v2 BR-87). 마감 시간을 따로 정했고, 아직 시작하지 않았고,
     * 모집 중이거나 마감 시간이 지나 닫힌 글이다.
     */
    public boolean isDeadlineExtendable(Instant now) {
        return deadlineCustom && !hasStarted(now)
                && (status == PostStatus.OPEN || (status == PostStatus.CLOSED && closedReason == ClosedReason.DEADLINE));
    }

    /**
     * 마감만 미룬다. 마감 시간이 지나 닫힌 글은 자리가 남으면 다시 모집 중이 된다. 재모집할지는 따로 묻지 않는다 (BR-87).
     * {@link #isDeadlineExtendable}와 {@link PostPolicy#validateExtension}을 먼저 확인한다.
     */
    public void extendDeadline(Instant newDeadlineAt, Instant now) {
        boolean reopen = needsReopenDecision(newDeadlineAt, now);
        planShortageCheck(newDeadlineAt);
        this.deadlineAt = newDeadlineAt;
        if (reopen) {
            move(PostTransition.SCHEDULE_REOPEN, now);
        }
    }

    /**
     * 작성자 취소. 모집 중이거나 모집 완료일 때만 모집 취소가 된다 (PRD 6장). 모집 취소에서는 어디로도 갈 수 없다.
     * 참가자와 시작 시간 확인은 호출하는 쪽이 먼저 끝낸다.
     */
    public void cancel(Instant now) {
        move(status == PostStatus.OPEN ? PostTransition.AUTHOR_CANCEL_FROM_OPEN : PostTransition.AUTHOR_CANCEL_FROM_CLOSED, now);
    }

    /**
     * 마감 시간이 지난 모집 중인 글을 모집 완료(마감)로 바꾼다 (PRD 6장: 모집 중 + 마감 시간 도달).
     * 정원으로 닫힌 글이나 이미 닫힌 글은 바꾸지 않는다 (전이표에 없다).
     *
     * @return 바뀌었으면 true
     */
    public boolean autoClose(Instant now) {
        if (status == PostStatus.OPEN && !now.isBefore(deadlineAt)) {
            move(PostTransition.DEADLINE_REACHED, now);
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
        if (isEnded(now) && status != PostStatus.ENDED) {
            move(status == PostStatus.OPEN ? PostTransition.END_REACHED_FROM_OPEN : PostTransition.END_REACHED_FROM_CLOSED, now);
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

    // ── 서버 시간으로 다시 판단 (FR-STATE-03, FR-STATE-04, PRD 10.3). 자동 마감·종료 작업이 늦어도 맞게 동작하게 한다. ──

    /** 종료됐는가. 저장된 상태가 종료이거나, 모집 중·모집 완료인데 종료 시간이 지났으면(자동 종료 전) 종료로 본다 (BR-08). */
    public boolean isEnded(Instant now) {
        return status == PostStatus.ENDED
                || ((status == PostStatus.OPEN || status == PostStatus.CLOSED) && !now.isBefore(endAt));
    }

    /** 작성자가 내용·일정을 바꾸거나 취소할 수 있는 글인가. 모집 취소된 글과 종료된 글은 바꿀 수 없다. */
    public boolean isChangeable(Instant now) {
        return status != PostStatus.CANCELLED && !isEnded(now);
    }

    /**
     * 서버 시간 기준의 상태. 저장된 값을 바꾸지 않고, 응답에 내보낼 값만 맞게 계산한다.
     * 종료 시간이 지났으면 종료, 모집 중인데 마감 시간이 지났으면 모집 완료(마감)로 본다.
     */
    public PostState effectiveState(Instant now) {
        if (isEnded(now)) {
            return new PostState(PostStatus.ENDED, null);
        }
        if (status == PostStatus.OPEN && !now.isBefore(deadlineAt)) {
            return new PostState(PostStatus.CLOSED, ClosedReason.DEADLINE);
        }
        return new PostState(status, closedReason);
    }

    /**
     * 전이표(PRD 6.2)에 있는 전이만 한다. 표에 없거나 6.3이 막는 전이는 로그를 남기고 거부한다.
     * 이 메서드가 상태와 닫힌 사유를 바꾸는 유일한 곳이다.
     */
    private void move(PostTransition transition, Instant now) {
        if (!transition.allowedFrom(status, closedReason)) {
            throw rejected("허용되지 않는 상태 전이: " + transition + " (현재 " + status
                    + (closedReason == null ? "" : "/" + closedReason) + ")");
        }
        if (transition.deadlineMustBeFuture() && !now.isBefore(deadlineAt)) {
            throw rejected("마감 시간이 지난 글은 모집 중으로 돌아갈 수 없다: " + transition);
        }
        status = transition.to();
        closedReason = transition.toReason();
    }

    private IllegalPostTransitionException rejected(String message) {
        log.warn("모집글 상태 변경 거부 postId={} {}", id, message);
        return new IllegalPostTransitionException(message);
    }

    public Long getId() {
        return id;
    }

    public Long getAuthorId() {
        return authorId;
    }

    public Long getClubId() {
        return clubId;
    }

    public JoinScope getJoinScope() {
        return joinScope;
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
        return new PostConditions(levelMin, levelMax, requiredGender, ageMin, ageMax, levelBasis, attendanceRateMin);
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
