package com.example.own.attendance.service;

import com.example.own.attendance.domain.Attendance;
import com.example.own.attendance.domain.AttendancePolicy;
import com.example.own.attendance.domain.AttendanceSheet;
import com.example.own.attendance.domain.AttendanceStatus;
import com.example.own.attendance.dto.AttendanceRecordRequest;
import com.example.own.attendance.dto.AttendanceResponse;
import com.example.own.attendance.repository.AttendanceRepository;
import com.example.own.attendance.repository.AttendanceSheetRepository;
import com.example.own.attendance.service.AttendanceRoles.Roles;
import com.example.own.attendance.service.GameParticipants.Participants;
import com.example.own.club.service.ClubPostAccess;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostStatus;
import com.example.own.post.repository.PostRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 출석 보기·기록과 대리인 (PRD v2 BR-42, BR-54~57).
 * 바꿀 때는 클럽 행, 모집글 행 순서로 잠근다. 그래서 권한과 참가자는 잠근 뒤의 지금 값이고,
 * 클럽장 넘기기·강퇴·나가기·참가 취소·자동 출석 처리와 겹치지 않는다.
 */
@Service
public class AttendanceService {

    private final PostRepository posts;
    private final AttendanceSheetRepository sheets;
    private final AttendanceRepository attendances;
    private final GameParticipants gameParticipants;
    private final AttendanceRoles attendanceRoles;
    private final AttendanceAssembler assembler;
    private final ClubPostAccess clubs;
    private final AttendanceNotifier notifier;
    private final Clock clock;

    AttendanceService(PostRepository posts, AttendanceSheetRepository sheets, AttendanceRepository attendances,
                      GameParticipants gameParticipants, AttendanceRoles attendanceRoles,
                      AttendanceAssembler assembler, ClubPostAccess clubs, AttendanceNotifier notifier,
                      Clock clock) {
        this.notifier = notifier;
        this.posts = posts;
        this.sheets = sheets;
        this.attendances = attendances;
        this.gameParticipants = gameParticipants;
        this.attendanceRoles = attendanceRoles;
        this.assembler = assembler;
        this.clubs = clubs;
        this.clock = clock;
    }

    /** 참가자(클럽 모임은 클럽 멤버도)만 본다. 모임이 끝나기 전에도 볼 수 있다. */
    @Transactional(readOnly = true)
    public AttendanceResponse get(long postId, long userId) {
        Game game = load(posts.findById(postId).orElseThrow(() -> new BusinessException(ErrorCode.POST_NOT_FOUND)));
        if (!game.participants().contains(userId)) {
            if (game.post().getClubId() == null) {
                throw new BusinessException(ErrorCode.FORBIDDEN);
            }
            if (clubs.roleOf(game.post().getClubId(), userId).isEmpty()) {
                throw new BusinessException(ErrorCode.NOT_CLUB_MEMBER);
            }
        }
        return assembler.assemble(game.post(), game.participants(), game.sheet(), game.roles(), userId,
                clock.instant());
    }

    /** 참가자 전원의 출석을 저장한다. 하나라도 어긋나면 아무것도 저장하지 않는다. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AttendanceResponse record(long postId, long userId, List<AttendanceRecordRequest.Item> records) {
        Game game = lock(postId);
        Instant now = clock.instant();
        if (!game.roles().isRecorder(userId)) {
            throw new BusinessException(ErrorCode.NOT_ATTENDANCE_RECORDER);
        }
        if (now.isBefore(game.post().getEndAt())) {
            throw new BusinessException(ErrorCode.POST_NOT_ENDED);
        }
        requireBeforeDeadline(game.post(), now);
        // 출석은 QR로만 인정한다. 여기서는 QR을 띄운 모임의 잘못된 기록만 고친다
        if (game.sheet() == null || !game.sheet().isQrOpened()) {
            throw new BusinessException(ErrorCode.ATTENDANCE_QR_NOT_OPENED);
        }

        Map<Long, AttendanceStatus> statuses = new HashMap<>();
        records.forEach(item -> statuses.put(item.userId(), item.status()));
        // 개수까지 봐야 두 번 들어간 사람을 찾는다
        if (records.size() != statuses.size() || !statuses.keySet().equals(game.participants().userIds())) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }

        Map<Long, Attendance> saved = attendances.findByPostId(postId).stream()
                .collect(Collectors.toMap(Attendance::getUserId, Function.identity()));
        List<Long> newNoShows = statuses.keySet().stream()
                .filter(id -> statuses.get(id) == AttendanceStatus.NO_SHOW)
                .filter(id -> !saved.containsKey(id) || saved.get(id).getStatus() != AttendanceStatus.NO_SHOW)
                .toList();
        statuses.forEach((participantId, status) -> {
            Attendance attendance = saved.get(participantId);
            if (attendance == null) {
                attendances.save(new Attendance(postId, participantId, status));
            } else {
                attendance.changeStatus(status);
            }
        });
        AttendanceSheet sheet = sheetOf(game);
        boolean first = !sheet.isRecorded();
        sheet.record(now);
        notifier.noShow(game.post(), newNoShows);
        if (first) {
            notifier.reviewOpened(game.post(), sheet, statuses.keySet().stream()
                    .filter(id -> statuses.get(id) == AttendanceStatus.PRESENT
                            || statuses.get(id) == AttendanceStatus.LATE)
                    .toList(), now);
        }
        return assembler.assemble(game.post(), game.participants(), sheet, game.roles(), userId, now);
    }

    /** 대리인을 정하거나 바꾼다. 클럽장이 경기 참가자가 아닐 때, 경기 참가자 중 클럽 멤버 한 명이다. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AttendanceResponse assignDeputy(long postId, long userId, long deputyId) {
        Game game = lock(postId);
        Instant now = clock.instant();
        requireClubPost(game);
        requireLeader(game, userId);
        requireBeforeDeadline(game.post(), now);
        if (!game.roles().leaderAbsent()) {
            throw new BusinessException(ErrorCode.LEADER_IS_PARTICIPANT);
        }
        Long memberId = game.roles().memberIds().get(deputyId);
        if (memberId == null) {
            throw new BusinessException(ErrorCode.INVALID_DEPUTY);
        }
        AttendanceSheet sheet = sheetOf(game);
        sheet.assignDeputy(deputyId, memberId, game.participants().participationIds().get(deputyId));
        Long before = game.roles().deputyId();
        if (before == null || before != deputyId) {
            if (before != null) {
                notifier.deputyChanged(game.post(), before, false);
            }
            notifier.deputyChanged(game.post(), deputyId, true);
        }
        return respond(game, sheet, userId, now);
    }

    /** 대리인을 해제한다. 없어도 성공이고, 이미 저장한 출석은 그대로다. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AttendanceResponse removeDeputy(long postId, long userId) {
        Game game = lock(postId);
        Instant now = clock.instant();
        requireClubPost(game);
        requireLeader(game, userId);
        requireBeforeDeadline(game.post(), now);
        if (game.sheet() != null) {
            game.sheet().clearDeputy();
        }
        if (game.roles().deputyId() != null) {
            notifier.deputyChanged(game.post(), game.roles().deputyId(), false);
        }
        return respond(game, game.sheet(), userId, now);
    }

    /** 대리인이 바뀐 뒤라 담당을 다시 계산한다. */
    private AttendanceResponse respond(Game game, AttendanceSheet sheet, long userId, Instant now) {
        Roles roles = attendanceRoles.of(game.post(), game.participants(), sheet);
        return assembler.assemble(game.post(), game.participants(), sheet, roles, userId, now);
    }

    private AttendanceSheet sheetOf(Game game) {
        return game.sheet() != null ? game.sheet() : sheets.save(new AttendanceSheet(game.post().getId()));
    }

    private static void requireClubPost(Game game) {
        if (game.post().getClubId() == null) {
            throw new BusinessException(ErrorCode.NO_GAME_RECORD);
        }
    }

    private static void requireLeader(Game game, long userId) {
        if (!game.roles().isLeader(userId)) {
            throw new BusinessException(ErrorCode.NOT_CLUB_LEADER);
        }
    }

    private static void requireBeforeDeadline(Post post, Instant now) {
        if (!now.isBefore(AttendancePolicy.recordDeadline(post.getEndAt()))) {
            throw new BusinessException(ErrorCode.ATTENDANCE_DEADLINE_PASSED);
        }
    }

    // 잠그기 전에 조회가 하나 있어서, 부르는 트랜잭션은 READ COMMITTED여야 잠근 뒤의 값을 본다
    private Game lock(long postId) {
        posts.findClubId(postId).ifPresent(clubs::lock);
        return load(posts.findByIdForUpdate(postId)
                .orElseThrow(() -> new BusinessException(ErrorCode.POST_NOT_FOUND)));
    }

    private Game load(Post post) {
        if (post.getStatus() == PostStatus.CANCELLED) {
            throw new BusinessException(ErrorCode.NO_GAME_RECORD);
        }
        Participants participants = gameParticipants.of(post);
        AttendanceSheet sheet = sheets.findByPostId(post.getId()).orElse(null);
        return new Game(post, participants, sheet, attendanceRoles.of(post, participants, sheet));
    }

    private record Game(Post post, Participants participants, AttendanceSheet sheet, Roles roles) {
    }
}
