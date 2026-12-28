package com.example.own.attendance.service;

import com.example.own.attendance.domain.Attendance;
import com.example.own.attendance.domain.AttendancePolicy;
import com.example.own.attendance.domain.AttendanceSheet;
import com.example.own.attendance.domain.AttendanceStatus;
import com.example.own.attendance.domain.HostAbsentReport;
import com.example.own.attendance.dto.AttendanceResponse;
import com.example.own.attendance.dto.QrResponse;
import com.example.own.attendance.repository.AttendanceRepository;
import com.example.own.attendance.repository.AttendanceSheetRepository;
import com.example.own.attendance.repository.HostAbsentReportRepository;
import com.example.own.attendance.service.GameParticipants.Participants;
import com.example.own.club.service.ClubPostAccess;
import com.example.own.global.config.ClockConfig;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostStatus;
import com.example.own.post.repository.PostRepository;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * QR 출석. 방장(작성자)이 모임 장소에서 QR을 만들고 참가자가 찍는다. 시작 15분 뒤까지 QR이 없으면
 * 참가자 절반 이상의 신고로 방장이 노쇼가 되고, 신고한 사람은 출석이 된다.
 * 모두 클럽 행, 모집글 행 순서로 잠근 뒤에 판단한다.
 */
@Service
public class AttendanceQrService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final PostRepository posts;
    private final AttendanceSheetRepository sheets;
    private final AttendanceRepository attendances;
    private final HostAbsentReportRepository reports;
    private final GameParticipants gameParticipants;
    private final AttendanceRoles attendanceRoles;
    private final AttendanceAssembler assembler;
    private final ClubPostAccess clubs;
    private final AttendanceNotifier notifier;
    private final Clock clock;

    AttendanceQrService(PostRepository posts, AttendanceSheetRepository sheets, AttendanceRepository attendances,
                        HostAbsentReportRepository reports, GameParticipants gameParticipants,
                        AttendanceRoles attendanceRoles, AttendanceAssembler assembler, ClubPostAccess clubs,
                        AttendanceNotifier notifier, Clock clock) {
        this.posts = posts;
        this.sheets = sheets;
        this.attendances = attendances;
        this.reports = reports;
        this.gameParticipants = gameParticipants;
        this.attendanceRoles = attendanceRoles;
        this.assembler = assembler;
        this.clubs = clubs;
        this.notifier = notifier;
        this.clock = clock;
    }

    /** 방장이 QR을 만든다. 다시 불러도 같은 QR이고, 부를 때마다 거리를 확인한다. 방장은 출석이 된다. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public QrResponse open(long postId, long userId, double latitude, double longitude) {
        Post post = lock(postId);
        Instant now = clock.instant();
        if (post.getAuthorId() != userId) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        if (now.isBefore(post.getStartAt().minus(AttendancePolicy.QR_OPENS_BEFORE_START))
                || !now.isBefore(post.getEndAt())) {
            throw new BusinessException(ErrorCode.QR_NOT_AVAILABLE);
        }
        AttendanceSheet sheet = sheetOf(postId);
        if (sheet.isHostAbsent()) {
            throw new BusinessException(ErrorCode.HOST_ABSENT_CONFIRMED);
        }
        // 좌표 없이 쓴 글은 거리를 잴 수 없어서 확인하지 않는다
        if (post.getLatitude() != null && AttendancePolicy.distanceMeters(post.getLatitude(), post.getLongitude(),
                latitude, longitude) > AttendancePolicy.QR_MAX_DISTANCE_METERS) {
            throw new BusinessException(ErrorCode.QR_TOO_FAR);
        }
        byte[] bytes = new byte[20];
        RANDOM.nextBytes(bytes);
        String token = sheet.openQr(HexFormat.of().formatHex(bytes), now);
        markPresent(postId, userId);
        return new QrResponse(token, ClockConfig.toSeoul(post.getEndAt()));
    }

    /** 참가자가 방장의 QR을 찍는다. 이미 출석이 있으면 그대로 둔다. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AttendanceResponse checkIn(long postId, long userId, String token) {
        Post post = lock(postId);
        Instant now = clock.instant();
        Participants participants = requireMember(post, userId);
        if (!now.isBefore(post.getEndAt())) {
            throw new BusinessException(ErrorCode.QR_NOT_AVAILABLE);
        }
        AttendanceSheet sheet = sheets.findByPostId(postId).orElse(null);
        if (sheet == null || !sheet.matchesQr(token)) {
            throw new BusinessException(ErrorCode.INVALID_QR);
        }
        if (attendances.findByPostIdAndUserId(postId, userId).isEmpty()) {
            attendances.save(new Attendance(postId, userId, AttendanceStatus.PRESENT));
        }
        return respond(post, participants, sheet, userId, now);
    }

    /** "방장이 안 왔어요". 두 번 눌러도 한 번으로 센다. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AttendanceResponse reportHostAbsent(long postId, long userId) {
        Post post = lock(postId);
        Instant now = clock.instant();
        Participants participants = requireMember(post, userId);
        AttendanceSheet sheet = sheetOf(postId);
        if (sheet.isQrOpened()
                || now.isBefore(post.getStartAt().plus(AttendancePolicy.HOST_ABSENT_AFTER_START))
                || !now.isBefore(AttendancePolicy.recordDeadline(post.getEndAt()))) {
            throw new BusinessException(ErrorCode.HOST_ABSENT_NOT_AVAILABLE);
        }
        List<Long> reporters = new ArrayList<>(reports.findByPostId(postId).stream()
                .map(HostAbsentReport::getUserId)
                .filter(participants::contains)
                .toList());
        if (!reporters.contains(userId)) {
            reports.save(new HostAbsentReport(postId, userId));
            reporters.add(userId);
        }
        if (sheet.isHostAbsent()) {
            markPresent(postId, userId);
        } else if (reporters.size() >= AttendancePolicy.hostAbsentReportsNeeded(participants.userIds().size() - 1)) {
            sheet.markHostAbsent(now);
            attendances.findByPostIdAndUserId(postId, post.getAuthorId()).ifPresentOrElse(
                    host -> host.changeStatus(AttendanceStatus.NO_SHOW),
                    () -> attendances.save(new Attendance(postId, post.getAuthorId(), AttendanceStatus.NO_SHOW)));
            reporters.forEach(reporter -> markPresent(postId, reporter));
            notifier.hostAbsent(post);
        }
        return respond(post, participants, sheet, userId, now);
    }

    private void markPresent(long postId, long userId) {
        attendances.findByPostIdAndUserId(postId, userId).ifPresentOrElse(
                attendance -> attendance.changeStatus(AttendanceStatus.PRESENT),
                () -> attendances.save(new Attendance(postId, userId, AttendanceStatus.PRESENT)));
    }

    /** 방장이 아닌 확정 참가자만 */
    private Participants requireMember(Post post, long userId) {
        Participants participants = gameParticipants.of(post);
        if (post.getAuthorId() == userId || !participants.contains(userId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        return participants;
    }

    private AttendanceResponse respond(Post post, Participants participants, AttendanceSheet sheet, long userId,
                                       Instant now) {
        return assembler.assemble(post, participants, sheet, attendanceRoles.of(post, participants, sheet), userId,
                now);
    }

    private AttendanceSheet sheetOf(long postId) {
        return sheets.findByPostId(postId).orElseGet(() -> sheets.save(new AttendanceSheet(postId)));
    }

    private Post lock(long postId) {
        posts.findClubId(postId).ifPresent(clubs::lock);
        Post post = posts.findByIdForUpdate(postId)
                .orElseThrow(() -> new BusinessException(ErrorCode.POST_NOT_FOUND));
        if (post.getStatus() == PostStatus.CANCELLED) {
            throw new BusinessException(ErrorCode.QR_NOT_AVAILABLE);
        }
        return post;
    }
}
