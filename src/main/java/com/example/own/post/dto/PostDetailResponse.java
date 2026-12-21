package com.example.own.post.dto;

import com.example.own.global.config.ClockConfig;
import com.example.own.post.domain.ClosedReason;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostConditions;
import com.example.own.post.domain.PostState;
import com.example.own.post.domain.PostStatus;
import com.example.own.user.domain.Region;
import com.example.own.user.domain.Sport;
import com.example.own.user.domain.User;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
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
     * 상세 응답. 보는 사람에 따라 달라지는 myParticipation과 joinable은 {@code PostDetailAssembler}가 계산해서 넘긴다.
     *
     * @param participants 작성자를 뺀 확정 참가자. 응답의 참가자 목록에는 작성자가 맨 앞에 들어간다
     * @param myParticipation 로그인하지 않았으면 null
     *
     * chatRoomId는 채팅 테이블을 Nest만 써서 Spring이 알 수 없으므로 항상 null이다 (Spring이 방 ID를 전달받는 방법은 계약에 없다).
     */
    public static PostDetailResponse of(Post post, User author, List<User> participants, String myParticipation,
                                        Joinable joinable, Instant now) {
        List<String> imageUrls = post.getImageUrls();
        PostState state = post.effectiveState(now);
        List<Participant> everyone = new ArrayList<>();
        everyone.add(new Participant(author.getId(), author.getNickname(), author.getProfileImageUrl(), true));
        for (User user : participants) {
            everyone.add(new Participant(user.getId(), user.getNickname(), user.getProfileImageUrl(), false));
        }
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
                everyone,
                myParticipation,
                joinable,
                null,
                ClockConfig.toSeoul(post.getCreatedAt()));
    }
}
