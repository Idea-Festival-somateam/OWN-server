package com.example.own.attendance.service;

import com.example.own.participation.domain.Participation;
import com.example.own.participation.domain.ParticipationStatus;
import com.example.own.participation.repository.ParticipationRepository;
import com.example.own.post.domain.Post;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/** 경기 참가자: 작성자와 확정 참가자. 클럽을 떠난 작성자도 들어간다 (PRD v2 BR-113). */
@Component
public class GameParticipants {

    private final ParticipationRepository participations;

    GameParticipants(ParticipationRepository participations) {
        this.participations = participations;
    }

    /** 작성자가 처음이고, 그다음은 신청한 순서다. */
    public Participants of(Post post) {
        Map<Long, Long> participationIds = new LinkedHashMap<>();
        participationIds.put(post.getAuthorId(), null);
        for (Participation participation : participations.findByPostIdAndStatusOrderByIdAsc(
                post.getId(), ParticipationStatus.CONFIRMED)) {
            participationIds.put(participation.getUserId(), participation.getId());
        }
        return new Participants(participationIds);
    }

    /** @param participationIds 사용자마다 참가 번호. 작성자는 참가 기록이 없어서 null이다 */
    public record Participants(Map<Long, Long> participationIds) {

        public Set<Long> userIds() {
            return participationIds.keySet();
        }

        public boolean contains(Long userId) {
            return participationIds.containsKey(userId);
        }
    }
}
