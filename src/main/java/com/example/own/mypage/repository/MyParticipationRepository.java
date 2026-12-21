package com.example.own.mypage.repository;

import com.example.own.mypage.domain.ParticipationScope;
import com.example.own.participation.domain.Participation;
import com.example.own.participation.domain.ParticipationStatus;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.TypedQuery;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Repository;

/**
 * 내 참가 모임 (FR-MY-02). 모임의 끝은 저장된 상태가 아니라 서버 시간으로 판단한다 (자동 종료 작업이 늦어도 맞게 나오도록).
 * <ul>
 *   <li>UPCOMING: 확정이고, 모집 취소·종료가 아니고 종료 시간 전. 시작이 가까운 순</li>
 *   <li>PAST: 확정이고, 모집 취소가 아니고 종료됨(상태 ENDED이거나 종료 시간이 지남). 시작이 늦은 순</li>
 *   <li>CANCELLED: 내가 취소했고 지금 확정 참가가 없는 모임(모임당 한 건, 가장 나중 취소), 또는 확정인데 모집이 취소된 모임. 시작이 늦은 순</li>
 * </ul>
 */
@Repository
public class MyParticipationRepository {

    public record Row(Participation participation, Post post) {
    }

    public record Result(List<Row> content, long total) {
    }

    private static final String FROM =
            " from Participation p, Post po where po.id = p.postId and p.userId = :userId and (";

    private static final String UPCOMING =
            "p.status = :confirmed and po.status in (:open, :closed) and po.endAt > :now";

    private static final String PAST = "p.status = :confirmed and (po.status = :ended "
            + "or (po.status in (:open, :closed) and po.endAt <= :now))";

    private static final String CANCELLED = "(p.status = :cancelled "
            + "and not exists (select c.id from Participation c where c.postId = p.postId and c.userId = p.userId "
            + "and c.status = :confirmed) "
            + "and p.id = (select max(m.id) from Participation m where m.postId = p.postId and m.userId = p.userId "
            + "and m.status = :cancelled)) "
            + "or (p.status = :confirmed and po.status = :cancelledPost)";

    @PersistenceContext
    private EntityManager em;

    public Result find(long userId, ParticipationScope scope, int page, int size, Instant now) {
        String condition = switch (scope) {
            case UPCOMING -> UPCOMING;
            case PAST -> PAST;
            case CANCELLED -> CANCELLED;
        };
        String order = scope == ParticipationScope.UPCOMING
                ? " order by po.startAt asc, p.id asc"
                : " order by po.startAt desc, p.id desc";

        TypedQuery<Long> count = em.createQuery("select count(p)" + FROM + condition + ")", Long.class);
        bind(count, scope, userId, now);
        long total = count.getSingleResult();
        if (total == 0) {
            return new Result(List.of(), 0);
        }
        TypedQuery<Object[]> query = em.createQuery("select p, po" + FROM + condition + ")" + order, Object[].class);
        bind(query, scope, userId, now);
        List<Row> rows = query.setFirstResult(page * size).setMaxResults(size).getResultList().stream()
                .map(r -> new Row((Participation) r[0], (Post) r[1])).toList();
        return new Result(rows, total);
    }

    private static void bind(TypedQuery<?> query, ParticipationScope scope, long userId, Instant now) {
        // 쿼리에 없는 이름을 바인딩하면 예외라서 범위마다 쓰는 값만 넣는다
        query.setParameter("userId", userId);
        query.setParameter("confirmed", ParticipationStatus.CONFIRMED);
        switch (scope) {
            case UPCOMING -> {
                query.setParameter("open", PostStatus.OPEN);
                query.setParameter("closed", PostStatus.CLOSED);
                query.setParameter("now", now);
            }
            case PAST -> {
                query.setParameter("ended", PostStatus.ENDED);
                query.setParameter("open", PostStatus.OPEN);
                query.setParameter("closed", PostStatus.CLOSED);
                query.setParameter("now", now);
            }
            case CANCELLED -> {
                query.setParameter("cancelled", ParticipationStatus.CANCELLED);
                query.setParameter("cancelledPost", PostStatus.CANCELLED);
            }
        }
    }
}
