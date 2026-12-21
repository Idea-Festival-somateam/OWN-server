package com.example.own.post.dto;

import com.example.own.global.config.ClockConfig;
import com.example.own.post.domain.ClosedReason;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostConditions;
import com.example.own.post.domain.PostStatus;
import com.example.own.user.domain.Region;
import com.example.own.user.domain.Sport;
import com.example.own.user.domain.User;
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
     * 방금 작성한 모집글의 응답. 참가자는 작성자 1명뿐이고, 작성자 본인이 보므로 myParticipation은 AUTHOR,
     * 자기 글이라 신청할 수 없다(OWN_POST). 단체 채팅방은 Nest가 post.created 이벤트를 받고 만들기 때문에 아직 없다.
     */
    public static PostDetailResponse ofCreated(Post post, User author) {
        List<String> imageUrls = post.getImageUrls();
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
                post.getStatus(),
                post.getClosedReason(),
                post.getConditions(),
                imageUrls.isEmpty() ? null : imageUrls.get(0),
                new Author(author.getId(), author.getNickname(), author.getProfileImageUrl()),
                post.getDescription(),
                imageUrls,
                List.of(new Participant(author.getId(), author.getNickname(), author.getProfileImageUrl(), true)),
                "AUTHOR",
                new Joinable(false, "OWN_POST"),
                null,
                ClockConfig.toSeoul(post.getCreatedAt()));
    }
}
