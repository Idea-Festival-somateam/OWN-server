package com.example.own.club.repository;

import com.example.own.club.domain.Club;
import com.example.own.club.domain.ClubKickedMember;
import com.example.own.club.domain.ClubMember;
import com.example.own.user.domain.Region;
import com.example.own.user.domain.Sport;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import java.util.Collection;
import java.util.Locale;
import org.springframework.data.jpa.domain.Specification;

/** 클럽 목록과 맞춤 추천의 조건 */
public final class ClubSpecs {

    private ClubSpecs() {
    }

    /** 이름에 q가 들어 있다. 영문 대소문자는 구분하지 않는다. %와 _도 글자 그대로 찾는다. */
    public static Specification<Club> nameContains(String q) {
        String pattern = "%" + q.toLowerCase(Locale.ROOT)
                .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        return (root, query, cb) -> cb.like(cb.lower(root.get("name")), pattern, '\\');
    }

    public static Specification<Club> regionIn(Collection<Region> regions) {
        return (root, query, cb) -> root.get("region").in(regions);
    }

    public static Specification<Club> sportIn(Collection<Sport> sports) {
        return (root, query, cb) -> root.get("sport").in(sports);
    }

    /** 이 사람이 가입하지 않은 클럽 */
    public static Specification<Club> notJoinedBy(long userId) {
        return (root, query, cb) -> {
            Subquery<Long> joined = query.subquery(Long.class);
            Root<ClubMember> member = joined.from(ClubMember.class);
            joined.select(member.get("clubId")).where(cb.equal(member.get("userId"), userId));
            return cb.not(root.get("id").in(joined));
        };
    }

    /** 이 사람을 강퇴하지 않은 클럽 (BR-112) */
    public static Specification<Club> notKickedFrom(long userId) {
        return (root, query, cb) -> {
            Subquery<Long> kicked = query.subquery(Long.class);
            Root<ClubKickedMember> row = kicked.from(ClubKickedMember.class);
            kicked.select(row.get("clubId")).where(cb.equal(row.get("userId"), userId));
            return cb.not(root.get("id").in(kicked));
        };
    }
}
