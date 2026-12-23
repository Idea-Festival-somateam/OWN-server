package com.example.own.post.repository;

import com.example.own.follow.domain.Follow;
import com.example.own.global.config.ClockConfig;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostSearchCriteria;
import com.example.own.post.domain.PostSort;
import com.example.own.post.domain.PostStatus;
import com.example.own.post.domain.PostStatusFilter;
import com.example.own.user.domain.Level;
import com.example.own.user.domain.Region;
import com.example.own.user.domain.Sport;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Repository;

/**
 * 모집글 목록 검색. 조건이 여럿이고 정렬 기준(남은 자리처럼 계산한 값)이 달라서 Criteria로 만든다.
 * 상태 조건은 저장된 값이 아니라 서버 시간 기준의 상태로 건다 (FR-STATE-03): 마감이 지났는데 아직 모집 중으로 저장된 글은
 * 모집 완료로, 종료 시간이 지난 글은 종료로 걸러진다. 자동 마감·종료 작업이 늦어도 목록의 status가 맞게 나온다.
 */
@Repository
public class PostSearchRepository {

    @PersistenceContext
    private EntityManager em;

    public record Result(List<Post> content, long total) {
    }

    /**
     * 목록·검색 (FR-POST-01~05). excludedAuthorIds(보는 사람과 차단 관계인 사람)의 글은 전체 개수에서도 빠지게
     * 처음부터 뺀다 (BR-25). 로그인하지 않았으면 비어 있다.
     */
    public Result search(PostSearchCriteria criteria, Collection<Long> excludedAuthorIds, Instant now) {
        CriteriaBuilder cb = em.getCriteriaBuilder();

        CriteriaQuery<Long> count = cb.createQuery(Long.class);
        Root<Post> countRoot = count.from(Post.class);
        count.select(cb.count(countRoot)).where(predicates(cb, countRoot, criteria, excludedAuthorIds, now));
        long total = em.createQuery(count).getSingleResult();
        if (total == 0) {
            return new Result(List.of(), 0);
        }

        CriteriaQuery<Post> query = cb.createQuery(Post.class);
        Root<Post> root = query.from(Post.class);
        query.select(root).where(predicates(cb, root, criteria, excludedAuthorIds, now))
                .orderBy(orders(cb, root, criteria.sort()));
        List<Post> content = em.createQuery(query)
                .setFirstResult(criteria.page() * criteria.size())
                .setMaxResults(criteria.size())
                .getResultList();
        return new Result(content, total);
    }

    /**
     * 인기 모집글 (BR-24a). 서버 시간 기준으로 모집 중인 글 중 확정 인원 / 정원 비율이 높은 순이고,
     * 비율이 같으면 일정(시작 시간)이 가까운 글이 먼저다. excludedAuthorIds(보는 사람과 차단 관계인 사람)의 글은 처음부터 뺀다.
     *
     * @param regions 이 지역의 글만 준다. 비었으면 전국이다
     */
    public List<Post> popular(int size, Collection<Region> regions, Collection<Long> excludedAuthorIds, Instant now) {
        CriteriaBuilder cb = em.getCriteriaBuilder();
        CriteriaQuery<Post> query = cb.createQuery(Post.class);
        Root<Post> root = query.from(Post.class);
        List<Predicate> where = new ArrayList<>();
        where.add(statusPredicate(cb, root, PostStatusFilter.OPEN, now));
        if (!regions.isEmpty()) {
            where.add(root.get("region").in(regions));
        }
        if (!excludedAuthorIds.isEmpty()) {
            where.add(cb.not(root.get("authorId").in(excludedAuthorIds)));
        }
        var ratio = cb.quot(cb.toDouble(root.<Integer>get("confirmedCount")), root.<Integer>get("capacity"));
        query.select(root).where(where.toArray(Predicate[]::new))
                .orderBy(cb.desc(ratio), cb.asc(root.get("startAt")), cb.asc(root.get("id")));
        return em.createQuery(query).setMaxResults(size).getResultList();
    }

    /**
     * 조건 추천의 후보 (BR-23). 서버 시간 기준으로 모집 중이고, 활동 지역과 관심 종목이 모두 맞는 글이다.
     * 종목이 기타인 글, 내가 쓴 글, 차단 관계인 사람의 글은 처음부터 뺀다. 참가 조건은 호출하는 쪽이 JoinCheck로 거른다.
     * 시작 시간이 빠른 순이다.
     */
    public List<Post> recommendationCandidates(Collection<Region> regions, Collection<Sport> sports, long userId,
                                               Collection<Long> excludedAuthorIds, Instant now) {
        if (regions.isEmpty() || sports.isEmpty()) {
            return List.of();
        }
        CriteriaBuilder cb = em.getCriteriaBuilder();
        CriteriaQuery<Post> query = cb.createQuery(Post.class);
        Root<Post> root = query.from(Post.class);
        List<Predicate> where = new ArrayList<>();
        where.add(statusPredicate(cb, root, PostStatusFilter.OPEN, now));
        where.add(root.get("region").in(regions));
        where.add(root.get("sport").in(sports.stream().filter(sport -> sport != Sport.OTHER).toList()));
        where.add(cb.notEqual(root.get("authorId"), userId));
        if (!excludedAuthorIds.isEmpty()) {
            where.add(cb.not(root.get("authorId").in(excludedAuthorIds)));
        }
        query.select(root).where(where.toArray(Predicate[]::new))
                .orderBy(cb.asc(root.get("startAt")), cb.asc(root.get("id")));
        return em.createQuery(query).getResultList();
    }

    /** AI 챗봇 추천 후보를 읽을 지역 범위 (BR-24) */
    public enum RegionScope {
        /** 주어진 지역의 글만 */
        INSIDE,
        /** 주어진 지역 밖의 글만. 지역이 비었으면 전국 */
        OUTSIDE
    }

    /**
     * AI 챗봇 추천의 1차 후보 (BR-24). 서버 시간 기준으로 모집 중인 글을 시작이 가까운 순으로 읽는다. 종목이 기타인 글도 포함한다.
     * 내가 쓴 글과 excludedAuthorIds(차단 관계)의 글은 처음부터 뺀다. 참가할 수 있는지는 호출하는 쪽이 JoinCheck로 거른다.
     * 활동 지역 글을 먼저 채우려고 regions 안(INSIDE)과 밖(OUTSIDE)을 따로 읽는다.
     */
    public List<Post> openPostsByStart(long userId, Collection<Region> regions, RegionScope scope,
                                       Collection<Long> excludedAuthorIds, Instant now, int offset, int size) {
        if (scope == RegionScope.INSIDE && regions.isEmpty()) {
            return List.of();
        }
        CriteriaBuilder cb = em.getCriteriaBuilder();
        CriteriaQuery<Post> query = cb.createQuery(Post.class);
        Root<Post> root = query.from(Post.class);
        List<Predicate> where = new ArrayList<>();
        where.add(statusPredicate(cb, root, PostStatusFilter.OPEN, now));
        if (!regions.isEmpty()) {
            Predicate inRegions = root.get("region").in(regions);
            where.add(scope == RegionScope.INSIDE ? inRegions : cb.not(inRegions));
        }
        where.add(cb.notEqual(root.get("authorId"), userId));
        if (!excludedAuthorIds.isEmpty()) {
            where.add(cb.not(root.get("authorId").in(excludedAuthorIds)));
        }
        query.select(root).where(where.toArray(Predicate[]::new))
                .orderBy(cb.asc(root.get("startAt")), cb.asc(root.get("id")));
        return em.createQuery(query).setFirstResult(offset).setMaxResults(size).getResultList();
    }

    /**
     * 그 사람이 주최한 모임 (BR-28). 모집 중, 모집 완료, 종료만 주고 모집 취소된 글은 뺀다. 시작 시간이 늦은 순이다.
     */
    public Result hosted(long authorId, int page, int size, Instant now) {
        CriteriaBuilder cb = em.getCriteriaBuilder();

        CriteriaQuery<Long> count = cb.createQuery(Long.class);
        Root<Post> countRoot = count.from(Post.class);
        count.select(cb.count(countRoot)).where(hostedPredicate(cb, countRoot, authorId, now));
        long total = em.createQuery(count).getSingleResult();
        if (total == 0) {
            return new Result(List.of(), 0);
        }

        CriteriaQuery<Post> query = cb.createQuery(Post.class);
        Root<Post> root = query.from(Post.class);
        query.select(root).where(hostedPredicate(cb, root, authorId, now))
                .orderBy(cb.desc(root.get("startAt")), cb.desc(root.get("id")));
        List<Post> content = em.createQuery(query).setFirstResult(page * size).setMaxResults(size).getResultList();
        return new Result(content, total);
    }

    /**
     * 내 모집글 (FR-MY-01). 상태를 주면 서버 시간 기준의 그 상태인 글만, 생략하면 모집 취소까지 모두 준다.
     * 시작 시간이 늦은 순이다.
     */
    public Result mine(long authorId, PostStatusFilter status, int page, int size, Instant now) {
        CriteriaBuilder cb = em.getCriteriaBuilder();

        CriteriaQuery<Long> count = cb.createQuery(Long.class);
        Root<Post> countRoot = count.from(Post.class);
        count.select(cb.count(countRoot)).where(minePredicate(cb, countRoot, authorId, status, now));
        long total = em.createQuery(count).getSingleResult();
        if (total == 0) {
            return new Result(List.of(), 0);
        }

        CriteriaQuery<Post> query = cb.createQuery(Post.class);
        Root<Post> root = query.from(Post.class);
        query.select(root).where(minePredicate(cb, root, authorId, status, now))
                .orderBy(cb.desc(root.get("startAt")), cb.desc(root.get("id")));
        List<Post> content = em.createQuery(query).setFirstResult(page * size).setMaxResults(size).getResultList();
        return new Result(content, total);
    }

    /**
     * 내가 팔로우한 사람들의 모집 중인 글 (FR-HOME-03, BR-27). 서버 시간 기준으로 모집 중인 글만, 최신순(작성 시간이 늦은 순)이다.
     * 차단하면 서로의 팔로우가 끊기지만(BR-25), 끊다가 실패해 팔로우가 남아도 차단 관계인 사람의 글이 나오지 않게
     * excludedAuthorIds(보는 사람과 차단 관계인 사람)를 처음부터 뺀다.
     */
    public Result following(long followerId, Collection<Long> excludedAuthorIds, int page, int size, Instant now) {
        CriteriaBuilder cb = em.getCriteriaBuilder();

        CriteriaQuery<Long> count = cb.createQuery(Long.class);
        Root<Post> countRoot = count.from(Post.class);
        count.select(cb.count(countRoot)).where(followingPredicate(cb, count, countRoot, followerId, excludedAuthorIds, now));
        long total = em.createQuery(count).getSingleResult();
        if (total == 0) {
            return new Result(List.of(), 0);
        }

        CriteriaQuery<Post> query = cb.createQuery(Post.class);
        Root<Post> root = query.from(Post.class);
        query.select(root).where(followingPredicate(cb, query, root, followerId, excludedAuthorIds, now))
                .orderBy(orders(cb, root, PostSort.LATEST));
        List<Post> content = em.createQuery(query).setFirstResult(page * size).setMaxResults(size).getResultList();
        return new Result(content, total);
    }

    private static Predicate minePredicate(CriteriaBuilder cb, Root<Post> root, long authorId, PostStatusFilter status,
                                           Instant now) {
        Predicate mine = cb.equal(root.get("authorId"), authorId);
        return status == null ? mine : cb.and(mine, statusPredicate(cb, root, status, now));
    }

    /** 작성자가 followerId가 팔로우한 사람이고(차단 관계인 사람 빼고), 서버 시간 기준으로 모집 중이다. */
    private static Predicate followingPredicate(CriteriaBuilder cb, CriteriaQuery<?> query, Root<Post> root,
                                                long followerId, Collection<Long> excludedAuthorIds, Instant now) {
        Subquery<Long> followees = query.subquery(Long.class);
        Root<Follow> follow = followees.from(Follow.class);
        followees.select(follow.get("followee").<Long>get("id"))
                .where(cb.equal(follow.get("follower").get("id"), followerId));
        List<Predicate> where = new ArrayList<>();
        where.add(root.get("authorId").in(followees));
        if (!excludedAuthorIds.isEmpty()) {
            where.add(cb.not(root.get("authorId").in(excludedAuthorIds)));
        }
        where.add(statusPredicate(cb, root, PostStatusFilter.OPEN, now));
        return cb.and(where.toArray(Predicate[]::new));
    }

    private static Predicate hostedPredicate(CriteriaBuilder cb, Root<Post> root, long authorId, Instant now) {
        return cb.and(cb.equal(root.get("authorId"), authorId), statusPredicate(cb, root, PostStatusFilter.ALL, now));
    }

    private static Predicate[] predicates(CriteriaBuilder cb, Root<Post> root, PostSearchCriteria c,
                                          Collection<Long> excludedAuthorIds, Instant now) {
        List<Predicate> where = new ArrayList<>();
        where.add(statusPredicate(cb, root, c.status(), now));
        if (!excludedAuthorIds.isEmpty()) {
            where.add(cb.not(root.get("authorId").in(excludedAuthorIds)));
        }

        if (c.q() != null && !c.q().isBlank()) {
            where.add(queryPredicate(cb, root, c.q().strip()));
        }
        if (c.regions() != null && !c.regions().isEmpty()) {
            where.add(root.get("region").in(c.regions()));
        }
        if (c.sports() != null && !c.sports().isEmpty()) {
            where.add(root.get("sport").in(c.sports()));
        }
        if (c.dateFrom() != null) {
            where.add(cb.greaterThanOrEqualTo(root.<Instant>get("startAt"),
                    c.dateFrom().atStartOfDay(ClockConfig.SEOUL).toInstant()));
        }
        if (c.dateTo() != null) {
            where.add(cb.lessThan(root.<Instant>get("startAt"),
                    c.dateTo().plusDays(1).atStartOfDay(ClockConfig.SEOUL).toInstant()));
        }
        if (c.timeSlots() != null && !c.timeSlots().isEmpty()) {
            List<Integer> hours = c.timeSlots().stream().flatMap(slot -> slot.hours().stream()).distinct().toList();
            where.add(root.get("startHour").in(hours));
        }
        if (c.level() != null) {
            where.add(levelPredicate(cb, root, c.level()));
        }
        return where.toArray(Predicate[]::new);
    }

    /** 제목, 직접 입력한 종목 이름, 한국어 종목 이름에 검색어가 들어 있다 (대소문자 구분 없음). */
    private static Predicate queryPredicate(CriteriaBuilder cb, Root<Post> root, String q) {
        String lower = q.toLowerCase(Locale.ROOT);
        String pattern = "%" + lower.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        List<Predicate> any = new ArrayList<>();
        any.add(cb.like(cb.lower(root.get("title")), pattern, '\\'));
        any.add(cb.like(cb.lower(root.get("sportOther")), pattern, '\\'));
        List<Sport> byName = Arrays.stream(Sport.values()).filter(s -> s.displayName().toLowerCase(Locale.ROOT).contains(lower)).toList();
        if (!byName.isEmpty()) {
            any.add(root.get("sport").in(byName));
        }
        return cb.or(any.toArray(Predicate[]::new));
    }

    /** 그 수준이 참가할 수 있는 모임: 최소 수준 이상이고 최대 수준 이하다. 조건이 없는 쪽은 통과한다. */
    private static Predicate levelPredicate(CriteriaBuilder cb, Root<Post> root, Level level) {
        List<Level> atMost = Arrays.stream(Level.values()).filter(l -> l.compareTo(level) <= 0).toList();
        List<Level> atLeast = Arrays.stream(Level.values()).filter(l -> l.compareTo(level) >= 0).toList();
        return cb.and(
                cb.or(cb.isNull(root.get("levelMin")), root.get("levelMin").in(atMost)),
                cb.or(cb.isNull(root.get("levelMax")), root.get("levelMax").in(atLeast)));
    }

    /** 서버 시간 기준의 상태로 거른다 (Post#effectiveState와 같은 판단). */
    private static Predicate statusPredicate(CriteriaBuilder cb, Root<Post> root, PostStatusFilter filter, Instant now) {
        var status = root.<PostStatus>get("status");
        var deadline = root.<Instant>get("deadlineAt");
        var end = root.<Instant>get("endAt");

        Predicate notEnded = cb.greaterThan(end, now);
        Predicate open = cb.and(cb.equal(status, PostStatus.OPEN), cb.greaterThan(deadline, now), notEnded);
        Predicate closed = cb.or(
                cb.and(cb.equal(status, PostStatus.CLOSED), notEnded),
                cb.and(cb.equal(status, PostStatus.OPEN), cb.lessThanOrEqualTo(deadline, now), notEnded));
        Predicate ended = cb.or(
                cb.equal(status, PostStatus.ENDED),
                cb.and(status.in(PostStatus.OPEN, PostStatus.CLOSED), cb.lessThanOrEqualTo(end, now)));
        Predicate cancelled = cb.equal(status, PostStatus.CANCELLED);

        return switch (filter) {
            case OPEN -> open;
            case CLOSED -> closed;
            case ENDED -> ended;
            case CANCELLED -> cancelled;
            case ALL -> cb.or(open, closed, ended);
        };
    }

    private static List<Order> orders(CriteriaBuilder cb, Root<Post> root, PostSort sort) {
        return switch (sort) {
            case LATEST -> List.of(cb.desc(root.get("createdAt")), cb.desc(root.get("id")));
            case START_SOON -> List.of(cb.asc(root.get("startAt")), cb.asc(root.get("id")));
            case REMAINING -> List.of(
                    cb.desc(cb.diff(root.<Integer>get("capacity"), root.<Integer>get("confirmedCount"))),
                    cb.asc(root.get("startAt")), cb.asc(root.get("id")));
            case DEADLINE_SOON -> List.of(cb.asc(root.get("deadlineAt")), cb.asc(root.get("id")));
        };
    }

}
