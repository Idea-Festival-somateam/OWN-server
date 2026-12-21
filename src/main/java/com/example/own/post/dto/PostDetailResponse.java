package com.example.own.post.dto;

import com.example.own.global.config.ClockConfig;
import com.example.own.post.domain.ClosedReason;
import com.example.own.post.domain.JoinCheck;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostConditions;
import com.example.own.post.domain.PostState;
import com.example.own.post.domain.PostStatus;
import com.example.own.user.domain.Region;
import com.example.own.user.domain.Sport;
import com.example.own.user.domain.User;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;

/** PostDetail (contracts/api/00-common.md 공통 객체, 03-posts.md). 시각은 +09:00으로 준다. */
public record PostDetailResponse(
        long postId,
        String title,
        Sport sport,
        String sportOther,
        Region region,
        String place,
        OffsetDateTime startAt,
        OffsetDateTime endAt,
        OffsetDateTime deadlineAt,
        boolean deadlineCustom,
        int capacity,
        int confirmedCount,
        PostStatus status,
        ClosedReason closedReason,
        PostConditions conditions,
        String thumbnailUrl,
        Author author,
        String description,
        List<String> imageUrls,
        List<Participant> participants,
        String myParticipation,
        Joinable joinable,
        Long chatRoomId,
        OffsetDateTime createdAt) {

    public record Author(long userId, String nickname, String profileImageUrl) {
    }

    public record Participant(long userId, String nickname, String profileImageUrl, boolean isAuthor) {
    }

    /** 참가 신청 가능 여부. reason은 참가 신청 에러 코드 중 하나다. */
    public record Joinable(boolean available, String reason) {
    }

    /**
     * 상세 조회 응답.
     *
     * @param viewerId 보는 사람. 로그인하지 않았으면 null이고 myParticipation도 null이다
     * @param now      서버 시간 (신청 가능 여부 판단용)
     *
     * 참가자 목록과 참가 상태는 참가 기능을 만들 때 확정 참가자를 더한다. 지금은 작성자뿐이다.
     * chatRoomId는 채팅 테이블을 Nest만 써서 Spring이 알 수 없으므로 항상 null이다 (Spring이 방 ID를 전달받는 방법은 계약에 없다).
     */
    public static PostDetailResponse of(Post post, User author, Long viewerId, Instant now) {
        List<String> imageUrls = post.getImageUrls();
        PostState state = post.effectiveState(now);
        String myParticipation = viewerId == null ? null : (viewerId.equals(post.getAuthorId()) ? "AUTHOR" : "NONE");
        Joinable joinable = JoinCheck.blockedBy(post, viewerId, now)
                .map(code -> new Joinable(false, code.name()))
                .orElseGet(() -> new Joinable(true, null));
        return new PostDetailResponse(
                post.getId(),
                post.getTitle(),
                post.getSport(),
                post.getSportOther(),
                post.getRegion(),
                post.getPlace(),
                ClockConfig.toSeoul(post.getStartAt()),
                ClockConfig.toSeoul(post.getEndAt()),
                ClockConfig.toSeoul(post.getDeadlineAt()),
                post.isDeadlineCustom(),
                post.getCapacity(),
                post.getConfirmedCount(),
                state.status(),
                state.closedReason(),
                post.getConditions(),
                imageUrls.isEmpty() ? null : imageUrls.get(0),
                new Author(author.getId(), author.getNickname(), author.getProfileImageUrl()),
                post.getDescription(),
                imageUrls,
                List.of(new Participant(author.getId(), author.getNickname(), author.getProfileImageUrl(), true)),
                myParticipation,
                joinable,
                null,
                ClockConfig.toSeoul(post.getCreatedAt()));
    }
}
