package com.example.own.post.service;

import com.example.own.club.domain.Club;
import com.example.own.club.repository.ClubRepository;
import com.example.own.post.domain.Post;
import com.example.own.post.dto.PostClubResponse;
import com.example.own.post.dto.PostSummaryResponse;
import com.example.own.post.repository.PostRepository;
import com.example.own.user.domain.User;
import com.example.own.user.repository.UserRepository;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * 모집글들을 PostSummary로 바꾼다. 목록, 인기 모집글, 팔로잉 모집글, 주최 모임, 마이페이지가 모두 같은 변환을 쓰도록 한곳에 둔다.
 * 작성자와 첫 사진은 글마다 따로 읽지 않고 한 번에 모아 읽는다.
 */
@Component
public class PostSummaryAssembler {

    private final UserRepository users;
    private final PostRepository posts;

    private final ClubRepository clubs;

    PostSummaryAssembler(UserRepository users, PostRepository posts, ClubRepository clubs) {
        this.clubs = clubs;
        this.users = users;
        this.posts = posts;
    }

    /** 받은 순서를 그대로 유지한다. 작성자 회원이 없는 글은 건너뛴다. */
    public List<PostSummaryResponse> summaries(List<Post> list, Instant now) {
        if (list.isEmpty()) {
            return List.of();
        }
        Set<Long> authorIds = list.stream().map(Post::getAuthorId).collect(Collectors.toSet());
        Map<Long, User> authors = users.findAllById(authorIds).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
        Map<Long, String> thumbnails = new HashMap<>();
        for (Object[] row : posts.findThumbnails(list.stream().map(Post::getId).toList())) {
            thumbnails.put((Long) row[0], (String) row[1]);
        }
        Map<Long, PostClubResponse> clubsById = clubs
                .findAllById(list.stream().map(Post::getClubId).filter(Objects::nonNull).distinct().toList()).stream()
                .collect(Collectors.toMap(Club::getId, club -> new PostClubResponse(club.getId(), club.getName())));
        return list.stream()
                .filter(post -> authors.containsKey(post.getAuthorId()))
                .map(post -> PostSummaryResponse.of(post, authors.get(post.getAuthorId()), thumbnails.get(post.getId()),
                        post.getClubId() == null ? null : clubsById.get(post.getClubId()), now))
                .toList();
    }
}
