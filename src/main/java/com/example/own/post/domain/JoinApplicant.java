package com.example.own.post.domain;

import com.example.own.user.domain.Gender;
import com.example.own.user.domain.Level;
import java.time.LocalDate;
import java.util.Set;

/**
 * 참가를 신청하는(또는 신청 가능 여부를 보는) 회원. 참가 조건 검사에 필요한 값만 담는다.
 *
 * @param level             그 모집글 종목에 정해 둔 운동 수준. 정하지 않았으면 null
 * @param ownLevel          그 종목의 OWN 등급. 기타 종목이거나 없으면 null
 * @param attendanceRate    출석률(%). 기록이 모자라 아직 보여주지 않으면 null
 * @param blockedWithAuthor 그 모집글 작성자와 차단 관계인가. 어느 쪽이 차단했든 true (BR-25)
 * @param membersOnlyClubIds 가입한 클럽과 그 클럽들의 연합 클럽. 멤버만 모집글에 쓴다 (PRD v2 BR-51)
 * @param kickedClubIds     강퇴된 클럽. 그 클럽의 모집글에는 참가할 수 없다
 */
public record JoinApplicant(long userId, Gender gender, LocalDate birthDate, Level level, Level ownLevel,
                            Integer attendanceRate, boolean blockedWithAuthor, Set<Long> membersOnlyClubIds, Set<Long> kickedClubIds) {

    /** 수준 조건과 비교할 수준. OWN 등급이 없으면 본인 수준이다 (BR-103) */
    public Level levelFor(LevelBasis basis) {
        return basis == LevelBasis.OWN_LEVEL && ownLevel != null ? ownLevel : level;
    }
}
