package com.example.own.attendance.service;

import com.example.own.attendance.domain.AttendanceSheet;
import com.example.own.attendance.service.GameParticipants.Participants;
import com.example.own.club.service.ClubPostAccess;
import com.example.own.post.domain.Post;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * 출석을 기록할 사람 (PRD v2 BR-42, BR-54). 클럽장이 경기 참가자면 클럽장, 아니면 대리인이다.
 * 저장된 대리인도 부를 때마다 지금의 클럽장, 멤버, 참가로 다시 확인한다.
 */
@Component
class AttendanceRoles {

    private final ClubPostAccess clubs;

    AttendanceRoles(ClubPostAccess clubs) {
        this.clubs = clubs;
    }

    Roles of(Post post, Participants participants, AttendanceSheet sheet) {
        // 개인 모임은 방장(작성자)이 기록한다. 대리인은 없다
        if (post.getClubId() == null) {
            return new Roles(post.getAuthorId(), false, null, Map.of());
        }
        Long leaderId = clubs.leaderOf(post.getClubId()).orElse(null);
        Map<Long, Long> memberIds = clubs.memberIdsOf(post.getClubId(), participants.userIds());
        boolean leaderAbsent = leaderId != null && !participants.contains(leaderId);

        Long deputyId = null;
        if (leaderAbsent && sheet != null && sheet.getDeputyUserId() != null) {
            Long candidate = sheet.getDeputyUserId();
            if (participants.contains(candidate)
                    && sheet.deputyMatches(memberIds.get(candidate), participants.participationIds().get(candidate))) {
                deputyId = candidate;
            }
        }
        return new Roles(leaderId, leaderAbsent, deputyId, memberIds);
    }

    /**
     * @param leaderId     해체된 클럽이면 null
     * @param leaderAbsent 클럽장이 있는데 경기 참가자가 아니다. 이때만 대리인을 정한다
     * @param deputyId     지금 유효한 대리인. 없으면 null
     * @param memberIds    경기 참가자 중 클럽 멤버인 사람의 멤버 번호. 대리인이 될 수 있는 사람이다
     */
    record Roles(Long leaderId, boolean leaderAbsent, Long deputyId, Map<Long, Long> memberIds) {

        boolean isLeader(long userId) {
            return leaderId != null && leaderId == userId;
        }

        boolean isRecorder(long userId) {
            return leaderAbsent ? deputyId != null && deputyId == userId : isLeader(userId);
        }
    }
}
