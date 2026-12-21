package com.example.own.post.domain;

import com.example.own.user.domain.Gender;
import com.example.own.user.domain.Level;
import java.time.LocalDate;

/**
 * 참가를 신청하는(또는 신청 가능 여부를 보는) 회원. 참가 조건 검사에 필요한 값만 담는다.
 *
 * @param level 그 모집글 종목에 정해 둔 운동 수준. 정하지 않았으면 null
 */
public record JoinApplicant(long userId, Gender gender, LocalDate birthDate, Level level) {
}
