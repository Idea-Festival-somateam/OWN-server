package com.example.own.post.service;

import com.example.own.user.domain.Level;
import com.example.own.grade.service.OwnLevels;
import com.example.own.attendance.service.AttendanceRates;
import com.example.own.block.service.BlockQuery;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.participation.domain.Participation;
import com.example.own.participation.domain.ParticipationStatus;
import com.example.own.participation.repository.ParticipationRepository;
import com.example.own.participation.service.SportLevels;
import com.example.own.post.domain.JoinApplicant;
import com.example.own.post.domain.JoinBlock;
import com.example.own.post.domain.JoinCheck;
import com.example.own.post.domain.JoinScope;
import com.example.own.club.repository.ClubRepository;
import com.example.own.club.service.ClubPostAccess;
import com.example.own.post.domain.Post;
import com.example.own.post.dto.PostClubResponse;
import com.example.own.post.dto.PostDetailResponse;
import com.example.own.user.domain.User;
import com.example.own.user.repository.UserRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * 모집글 상세 응답을 만든다 (작성자, 확정 참가자, 보는 사람의 참가 상태와 신청 가능 여부).
 * 작성·조회·수정·일정 변경·모집 취소가 모두 같은 모양의 PostDetail을 돌려주므로 한곳에서 만든다.
 */
@Component
public class PostDetailAssembler {

    private final OwnLevels ownLevels;
    private final UserRepository users;
    private final ParticipationRepository participations;
    private final SportLevels sportLevels;
    private final BlockQuery blockQuery;
    private final ClubRepository clubs;
    private final ClubPostAccess clubAccess;
    private final AttendanceRates attendanceRates;

    PostDetailAssembler(UserRepository users, ParticipationRepository participations, SportLevels sportLevels,
                        BlockQuery blockQuery, ClubRepository clubs, ClubPostAccess clubAccess,
                        AttendanceRates attendanceRates,
            OwnLevels ownLevels) {
        this.ownLevels = ownLevels;
        this.attendanceRates = attendanceRates;
        this.clubs = clubs;
        this.clubAccess = clubAccess;
        this.users = users;
        this.participations = participations;
        this.sportLevels = sportLevels;
        this.blockQuery = blockQuery;
    }

    /** @param viewerId 보는 사람. 로그인하지 않았으면 null */
    public PostDetailResponse assemble(Post post, Long viewerId, Instant now) {
        User author = users.findById(post.getAuthorId())
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        List<Participation> confirmed =
                participations.findByPostIdAndStatusOrderByIdAsc(post.getId(), ParticipationStatus.CONFIRMED);
        List<PostDetailResponse.Participant> participants = participantList(author, confirmed);

        String myParticipation = null;
        boolean viaAlliance = false;
        PostDetailResponse.Joinable joinable;
        User viewer = viewerId == null ? null : users.findById(viewerId).orElse(null);
        if (viewer == null) {
            joinable = joinable(post, null, false, now);
        } else {
            boolean isConfirmed = confirmed.stream().anyMatch(p -> p.getUserId().equals(viewer.getId()));
            myParticipation = myParticipation(post, viewer, isConfirmed);
            ClubPostAccess.Standing standing = clubAccess.standingOf(viewer.getId());
            Level selfLevel = sportLevels.levelOf(viewer.getId(), post.getSport(), post.getSportOther()).orElse(null);
            JoinApplicant applicant = new JoinApplicant(viewer.getId(), viewer.getGender(), viewer.getBirthDate(),
                    selfLevel, ownLevels.of(viewer.getId(), post.getSport(), selfLevel),
                    attendanceRates.of(viewer.getId()).rate(),
                    blockQuery.isBlockedBetween(viewer.getId(), post.getAuthorId()),
                    standing.membersOnlyClubIds(), standing.kickedClubIds());
            joinable = joinable(post, applicant, isConfirmed, now);
            viaAlliance = post.getJoinScope() == JoinScope.MEMBERS_ONLY && standing.onlyViaAlliance(post.getClubId());
        }
        PostClubResponse club = post.getClubId() == null ? null
                : clubs.findById(post.getClubId())
                        .map(found -> new PostClubResponse(found.getId(), found.getName()))
                        .orElse(null);
        return PostDetailResponse.of(post, author, participants, myParticipation, joinable, viaAlliance, club, now);
    }

    /** 작성자가 맨 앞이고 확정 참가자가 신청한 순서대로 온다. 작성자와 확정 참가자의 최소 정보만 담는다 (FR-JOIN-06). */
    public List<PostDetailResponse.Participant> participants(Post post) {
        User author = users.findById(post.getAuthorId())
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        return participantList(author,
                participations.findByPostIdAndStatusOrderByIdAsc(post.getId(), ParticipationStatus.CONFIRMED));
    }

    private List<PostDetailResponse.Participant> participantList(User author, List<Participation> confirmed) {
        Map<Long, User> byId = users.findAllById(confirmed.stream().map(Participation::getUserId).toList()).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
        List<PostDetailResponse.Participant> everyone = new ArrayList<>();
        everyone.add(toParticipant(author, true));
        for (Participation p : confirmed) {
            User user = byId.get(p.getUserId());
            if (user != null) {
                everyone.add(toParticipant(user, false));
            }
        }
        return everyone;
    }

    private static PostDetailResponse.Participant toParticipant(User user, boolean isAuthor) {
        return new PostDetailResponse.Participant(user.getId(), user.getNickname(), user.getProfileImageUrl(), isAuthor);
    }

    private String myParticipation(Post post, User viewer, boolean isConfirmed) {
        if (viewer.getId().equals(post.getAuthorId())) {
            return "AUTHOR";
        }
        if (isConfirmed) {
            return "CONFIRMED";
        }
        boolean cancelledBefore = participations.existsByPostIdAndUserIdAndStatus(post.getId(), viewer.getId(),
                ParticipationStatus.CANCELLED);
        return cancelledBefore ? "CANCELLED" : "NONE";
    }

    /** 이미 확정된 사람은 신청할 필요가 없어서 신청 불가로 보이되 이유 코드는 없다 (재신청은 에러가 아니라 200이다). */
    private static PostDetailResponse.Joinable joinable(Post post, JoinApplicant applicant, boolean alreadyConfirmed,
                                                        Instant now) {
        if (alreadyConfirmed) {
            return new PostDetailResponse.Joinable(false, null);
        }
        return JoinCheck.blockedBy(post, applicant, now)
                .map((JoinBlock block) -> new PostDetailResponse.Joinable(false, block.code().name()))
                .orElseGet(() -> new PostDetailResponse.Joinable(true, null));
    }
}
