package com.example.own.post.domain;

import com.example.own.global.config.ClockConfig;
import com.example.own.global.error.ErrorCode;
import com.example.own.global.error.ErrorResponse.Detail;
import com.example.own.user.domain.Level;
import java.time.Instant;
import java.time.Period;
import java.util.List;
import java.util.Optional;

/**
 * 참가 신청이 막히는 이유를 PRD BR-09 순서대로 찾는다. 참가 신청 API와 상세 조회의 joinable이 같은 검사를 쓴다.
 * <ol>
 *   <li>모집 중 (POST_NOT_OPEN)</li>
 *   <li>마감 시간 전 (DEADLINE_PASSED)</li>
 *   <li>작성자가 아님 (OWN_POST)</li>
 *   <li>클럽 모집글: 강퇴되지 않았고, 멤버만 글이면 그 클럽이나 연합 클럽의 멤버임
 *       (CLUB_KICKED, CLUB_MEMBERS_ONLY, PRD v2 BR-30, BR-46, BR-51)</li>
 *   <li>참가 조건: 운동 수준, 성별, 나이, 출석률 (LEVEL_NOT_SET, CONDITION_NOT_MET, 출석률은 PRD v2 BR-69)</li>
 *   <li>이미 확정된 참가가 없음. 이건 에러가 아니라 200과 기존 참가 정보라서 호출하는 쪽이 먼저 처리한다</li>
 *   <li>확정 인원 &lt; 정원 (CAPACITY_FULL)</li>
 *   <li>작성자와 차단 관계 없음. 어느 쪽이 차단했든 막는다 (BLOCKED_USER, BR-25)</li>
 * </ol>
 */
public final class JoinCheck {

    private JoinCheck() {
    }

    /**
     * @param applicant 신청하는 회원. 로그인하지 않았으면 null이고, 회원에 따라 달라지는 검사(작성자, 조건, 차단)는 건너뛴다
     * @return 신청할 수 없는 이유. 신청할 수 있으면 비어 있다
     */
    public static Optional<JoinBlock> blockedBy(Post post, JoinApplicant applicant, Instant now) {
        // 종료 시간이 지났으면 자동 종료 전이라도 신청할 수 없다 (BR-08)
        if (post.getStatus() != PostStatus.OPEN || post.isEnded(now)) {
            return Optional.of(new JoinBlock(ErrorCode.POST_NOT_OPEN));
        }
        if (!now.isBefore(post.getDeadlineAt())) {
            return Optional.of(new JoinBlock(ErrorCode.DEADLINE_PASSED));
        }
        if (applicant != null && applicant.userId() == post.getAuthorId()) {
            return Optional.of(new JoinBlock(ErrorCode.OWN_POST));
        }
        if (applicant != null && post.getClubId() != null) {
            if (applicant.kickedClubIds().contains(post.getClubId())) {
                return Optional.of(new JoinBlock(ErrorCode.CLUB_KICKED));
            }
            if (post.getJoinScope() == JoinScope.MEMBERS_ONLY && !applicant.membersOnlyClubIds().contains(post.getClubId())) {
                return Optional.of(new JoinBlock(ErrorCode.CLUB_MEMBERS_ONLY));
            }
        }
        if (applicant != null) {
            Optional<JoinBlock> condition = conditionBlock(post, applicant);
            if (condition.isPresent()) {
                return condition;
            }
        }
        if (post.getConfirmedCount() >= post.getCapacity()) {
            return Optional.of(new JoinBlock(ErrorCode.CAPACITY_FULL));
        }
        if (applicant != null && applicant.blockedWithAuthor()) {
            return Optional.of(new JoinBlock(ErrorCode.BLOCKED_USER));
        }
        return Optional.empty();
    }

    /** 운동 수준, 성별, 나이, 출석률 순서로 보고 처음 어긋난 것을 돌려준다 (BR-02). */
    private static Optional<JoinBlock> conditionBlock(Post post, JoinApplicant applicant) {
        PostConditions c = post.getConditions();
        if (c.levelMin() != null || c.levelMax() != null) {
            // 그 종목 수준을 정하지 않았으면 신청을 받지 않는다. 앱이 수준을 입력받아 저장한 뒤 다시 신청한다
            if (applicant.level() == null) {
                return Optional.of(new JoinBlock(ErrorCode.LEVEL_NOT_SET));
            }
            // 기준이 OWN 등급이어도 본인 수준을 정한 적은 있어야 한다 (PRD v2 BR-106)
            Level level = applicant.levelFor(c.levelBasis());
            if ((c.levelMin() != null && level.compareTo(c.levelMin()) < 0)
                    || (c.levelMax() != null && level.compareTo(c.levelMax()) > 0)) {
                return Optional.of(notMet("level", "OUT_OF_RANGE"));
            }
        }
        if (c.gender() != null && c.gender() != applicant.gender()) {
            return Optional.of(notMet("gender", "MISMATCH"));
        }
        if (c.ageMin() != null || c.ageMax() != null) {
            if (applicant.birthDate() == null) {
                // 생년월일을 모르면 나이 조건을 만족한다고 볼 수 없다
                return Optional.of(notMet("age", "OUT_OF_RANGE"));
            }
            // 나이는 모임 날짜 기준 만 나이다 (BR-02)
            int age = Period.between(applicant.birthDate(), post.getStartAt().atZone(ClockConfig.SEOUL).toLocalDate())
                    .getYears();
            if ((c.ageMin() != null && age < c.ageMin()) || (c.ageMax() != null && age > c.ageMax())) {
                return Optional.of(notMet("age", "OUT_OF_RANGE"));
            }
        }
        // 기록이 모자라 출석률이 없는 사람은 통과한다. 새로 가입한 사람이 막히지 않게 한다
        if (c.attendanceRateMin() != null && applicant.attendanceRate() != null
                && applicant.attendanceRate() < c.attendanceRateMin()) {
            return Optional.of(notMet("attendanceRate", "OUT_OF_RANGE"));
        }
        return Optional.empty();
    }

    private static JoinBlock notMet(String field, String reason) {
        return new JoinBlock(ErrorCode.CONDITION_NOT_MET, List.of(new Detail(field, reason)));
    }
}
