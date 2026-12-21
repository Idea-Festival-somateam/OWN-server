package com.example.own.post.repository;

import com.example.own.global.config.ClockConfig;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostSearchCriteria;
import com.example.own.post.domain.PostSort;
import com.example.own.post.domain.PostStatus;
import com.example.own.user.domain.Level;
import com.example.own.user.domain.Sport;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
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

    public Result search(PostSearchCriteria criteria, Instant now) {
        CriteriaBuilder cb = em.getCriteriaBuilder();

        CriteriaQuery<Long> count = cb.createQuery(Long.class);
        Root<Post> countRoot = count.from(Post.class);
        count.select(cb.count(countRoot)).where(predicates(cb, countRoot, criteria, now));
        long total = em.createQuery(count).getSingleResult();
        if (total == 0) {
            return new Result(List.of(), 0);
        }

        CriteriaQuery<Post> query = cb.createQuery(Post.class);
        Root<Post> root = query.from(Post.class);
        query.select(root).where(predicates(cb, root, criteria, now)).orderBy(orders(cb, root, criteria.sort()));
        List<Post> content = em.createQuery(query)
                .setFirstResult(criteria.page() * criteria.size())
                .setMaxResults(criteria.size())
                .getResultList();
        return new Result(content, total);
    }

    private static Predicate[] predicates(CriteriaBuilder cb, Root<Post> root, PostSearchCriteria c, Instant now) {
        List<Predicate> where = new ArrayList<>();
        where.add(statusPredicate(cb, root, c, now));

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
    private static Predicate statusPredicate(CriteriaBuilder cb, Root<Post> root, PostSearchCriteria c, Instant now) {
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

        return switch (c.status()) {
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
