package com.example.own.promotion.repository;

import com.example.own.user.domain.Gender;
import com.example.own.user.domain.PreferredTime;
import com.example.own.user.domain.Region;
import com.example.own.user.domain.Sport;
import com.example.own.user.domain.User;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** 홍보 받을 사람을 고를 때 여러 회원을 한 번에 읽는다. */
public interface PromotionCandidateRepository extends Repository<User, Long> {

    record Person(long userId, Gender gender, LocalDate birthDate) {
    }

    record Time(long userId, PreferredTime preferredTime) {
    }

    /** 활동 지역과 관심 종목이 맞는 회원 (조건 추천의 후보와 같은 기준, PRD BR-23) */
    @Query("""
            select distinct u.id from User u join u.regions r join u.sports s
            where r = :region and s.sport = :sport
            """)
    Set<Long> findMatchingIds(@Param("region") Region region, @Param("sport") Sport sport);

    @Query("""
            select new com.example.own.promotion.repository.PromotionCandidateRepository$Person(
                u.id, u.gender, u.birthDate)
            from User u where u.id in :userIds
            """)
    List<Person> findPeople(@Param("userIds") Collection<Long> userIds);

    @Query("""
            select new com.example.own.promotion.repository.PromotionCandidateRepository$Time(u.id, t)
            from User u join u.preferredTimes t where u.id in :userIds
            """)
    List<Time> findPreferredTimes(@Param("userIds") Collection<Long> userIds);
}
