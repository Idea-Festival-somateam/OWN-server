package com.example.own.attendance.service;

import com.example.own.attendance.domain.Attendance;
import com.example.own.attendance.domain.AttendancePolicy;
import com.example.own.attendance.domain.AttendanceSheet;
import com.example.own.attendance.domain.AttendanceStatus;
import com.example.own.attendance.domain.HostAbsentReport;
import com.example.own.attendance.dto.AttendanceResponse;
import com.example.own.attendance.repository.AttendanceRepository;
import com.example.own.attendance.repository.HostAbsentReportRepository;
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

    private final HostAbsentReportRepository reports;

    AttendanceAssembler(AttendanceRepository attendances, UserRepository users, HostAbsentReportRepository reports) {
        this.reports = reports;
        this.attendances = attendances;
        this.users = users;
    }

    /** @param sheet 대리인도 기록도 없으면 null */
    AttendanceResponse assemble(Post post, Participants participants, AttendanceSheet sheet, Roles roles,
                                long viewerId, Instant now) {
        Instant deadline = AttendancePolicy.recordDeadline(post.getEndAt());
        boolean beforeDeadline = now.isBefore(deadline);
        boolean recorded = sheet != null && sheet.isRecorded();
        boolean qrOpened = sheet != null && sheet.isQrOpened();

        Instant recordedAt = recorded ? sheet.getRecordedAt() : null;
        // QR로 찍은 출석은 마감 전에도 바로 보여준다
        Map<Long, AttendanceStatus> statuses = new HashMap<>();
        for (Attendance attendance : attendances.findByPostId(post.getId())) {
            statuses.put(attendance.getUserId(), attendance.getStatus());
        }
        boolean canRecord = qrOpened && beforeDeadline && !now.isBefore(post.getEndAt())
                && roles.isRecorder(viewerId);
        boolean canSetDeputy = post.getClubId() != null && beforeDeadline && roles.leaderAbsent()
                && roles.isLeader(viewerId);

        Map<Long, User> byId = users.findAllById(participants.userIds()).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
        List<AttendanceResponse.Participant> items = participants.userIds().stream()
                .filter(byId::containsKey)
                .map(userId -> {
                    User user = byId.get(userId);
                    return new AttendanceResponse.Participant(userId, user.getNickname(), user.getProfileImageUrl(),
                            userId.equals(post.getAuthorId()),
                            statuses.get(userId),
                            canSetDeputy ? roles.memberIds().containsKey(userId) : null);
                })
                .toList();
        return new AttendanceResponse(post.getId(), ClockConfig.toSeoul(deadline),
                recordedAt == null ? null : ClockConfig.toSeoul(recordedAt),
                recorded && sheet.isAutoRecorded(), canRecord, canSetDeputy,
                deputy(byId.get(roles.deputyId())), items,
                qr(post, participants, sheet, viewerId, statuses.get(viewerId), now));
    }

    private AttendanceResponse.Qr qr(Post post, Participants participants, AttendanceSheet sheet, long viewerId,
                                     AttendanceStatus myStatus, Instant now) {
        boolean opened = sheet != null && sheet.isQrOpened();
        boolean hostAbsent = sheet != null && sheet.isHostAbsent();
        boolean host = post.getAuthorId() == viewerId;
        boolean member = !host && participants.contains(viewerId);
        Instant opensAt = post.getStartAt().minus(AttendancePolicy.QR_OPENS_BEFORE_START);
        Instant reportableAt = post.getStartAt().plus(AttendancePolicy.HOST_ABSENT_AFTER_START);
        boolean running = now.isBefore(post.getEndAt());

        List<Long> reporters = reports.findByPostId(post.getId()).stream()
                .map(HostAbsentReport::getUserId)
                .filter(participants::contains)
                .toList();
        boolean reported = reporters.contains(viewerId);
        return new AttendanceResponse.Qr(opened, hostAbsent,
                host && !hostAbsent && running && !now.isBefore(opensAt),
                member && opened && running && myStatus == null,
                member && !opened && !reported && !now.isBefore(reportableAt)
                        && now.isBefore(AttendancePolicy.recordDeadline(post.getEndAt())),
                reported, reporters.size(),
                AttendancePolicy.hostAbsentReportsNeeded(participants.userIds().size() - 1), myStatus,
                ClockConfig.toSeoul(opensAt), ClockConfig.toSeoul(reportableAt),
                post.getLatitude() != null);
    }

    private static AttendanceResponse.Deputy deputy(User user) {
        return user == null ? null
                : new AttendanceResponse.Deputy(user.getId(), user.getNickname(), user.getProfileImageUrl());
    }
}
