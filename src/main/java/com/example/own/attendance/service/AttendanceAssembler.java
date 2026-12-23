package com.example.own.attendance.service;

import com.example.own.attendance.domain.Attendance;
import com.example.own.attendance.domain.AttendancePolicy;
import com.example.own.attendance.domain.AttendanceSheet;
import com.example.own.attendance.domain.AttendanceStatus;
import com.example.own.attendance.dto.AttendanceResponse;
import com.example.own.attendance.repository.AttendanceRepository;
import com.example.own.attendance.service.AttendanceRoles.Roles;
import com.example.own.attendance.service.GameParticipants.Participants;
import com.example.own.global.config.ClockConfig;
import com.example.own.post.domain.Post;
import com.example.own.user.domain.User;
import com.example.own.user.repository.UserRepository;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** 출석 보기 응답을 만든다. */
@Component
class AttendanceAssembler {

    private final AttendanceRepository attendances;
    private final UserRepository users;

    AttendanceAssembler(AttendanceRepository attendances, UserRepository users) {
        this.attendances = attendances;
        this.users = users;
    }

    /** @param sheet 대리인도 기록도 없으면 null */
    AttendanceResponse assemble(Post post, Participants participants, AttendanceSheet sheet, Roles roles,
                                long viewerId, Instant now) {
        Instant deadline = AttendancePolicy.recordDeadline(post.getEndAt());
        boolean beforeDeadline = now.isBefore(deadline);
        boolean recorded = sheet != null && sheet.isRecorded();
        // 기한이 지났는데 자동 처리 전이면 처리된 것으로 보여준다 (BR-56)
        boolean autoPending = !recorded && !beforeDeadline;

        Instant recordedAt = recorded ? sheet.getRecordedAt() : autoPending ? deadline : null;
        Map<Long, AttendanceStatus> statuses = new HashMap<>();
        if (recorded) {
            for (Attendance attendance : attendances.findByPostId(post.getId())) {
                statuses.put(attendance.getUserId(), attendance.getStatus());
            }
        }
        boolean canRecord = beforeDeadline && !now.isBefore(post.getEndAt()) && roles.isRecorder(viewerId);
        boolean canSetDeputy = beforeDeadline && roles.leaderAbsent() && roles.isLeader(viewerId);

        Map<Long, User> byId = users.findAllById(participants.userIds()).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
        List<AttendanceResponse.Participant> items = participants.userIds().stream()
                .filter(byId::containsKey)
                .map(userId -> {
                    User user = byId.get(userId);
                    return new AttendanceResponse.Participant(userId, user.getNickname(), user.getProfileImageUrl(),
                            userId.equals(post.getAuthorId()),
                            autoPending ? AttendanceStatus.PRESENT : statuses.get(userId),
                            canSetDeputy ? roles.memberIds().containsKey(userId) : null);
                })
                .toList();
        return new AttendanceResponse(post.getId(), ClockConfig.toSeoul(deadline),
                recordedAt == null ? null : ClockConfig.toSeoul(recordedAt),
                autoPending || (recorded && sheet.isAutoRecorded()), canRecord, canSetDeputy,
                deputy(byId.get(roles.deputyId())), items);
    }

    private static AttendanceResponse.Deputy deputy(User user) {
        return user == null ? null
                : new AttendanceResponse.Deputy(user.getId(), user.getNickname(), user.getProfileImageUrl());
    }
}
