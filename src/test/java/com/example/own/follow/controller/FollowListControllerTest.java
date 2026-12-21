package com.example.own.follow.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.global.paging.IdCursor;
import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.support.UserRows;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/**
 * contracts/api/02-profile.md의 GET /v1/users/{userId}/followers·followings (PRD FR-PROF-07, BR-27, BR-25).
 * 없는 사용자 404, 보는 사람과 차단 관계인 사람 빼기는 2026-12-21에 정했다.
 */
@SpringBootTest
@Transactional
class FollowListControllerTest {

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    JwtTokenProvider tokenProvider;

    MockMvc mockMvc;
    long meId;
    long targetId;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        meId = UserRows.insert(jdbc, "me@example.com", "나");
        targetId = UserRows.insert(jdbc, "target@example.com", "셔틀콕");
    }

    // ---------- 응답 모양과 순서 ----------

    @Test
    void 팔로워_목록은_계약의_네_필드와_커서_응답이다() throws Exception {
        long a = UserRows.insert(jdbc, "a@example.com", "스매시");
        jdbc.update("update users set profile_image_url = 'https://cdn.example.com/a.png' where id = ?", a);
        follow(a, targetId);

        followers(meId, targetId, null, null)
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        { "content": [ { "userId": %d, "nickname": "스매시",
                                         "profileImageUrl": "https://cdn.example.com/a.png", "isFollowing": false } ],
                          "nextCursor": null, "hasNext": false }
                        """.formatted(a), JsonCompareMode.STRICT));
    }

    @Test
    void 팔로워_목록은_최근에_팔로우한_순이고_그_사람을_팔로우하는_사람만_있다() throws Exception {
        long a = UserRows.insert(jdbc, "a@example.com", "에이");
        long b = UserRows.insert(jdbc, "b@example.com", "비");
        long c = UserRows.insert(jdbc, "c@example.com", "씨");
        follow(a, targetId);
        follow(c, targetId);
        follow(b, targetId);
        follow(targetId, a); // 셔틀콕이 팔로우하는 쪽은 팔로워 목록에 없다
        follow(a, c);        // 다른 사람끼리의 팔로우

        followers(meId, targetId, null, null)
                .andExpect(jsonPath("$.content.length()").value(3))
                .andExpect(jsonPath("$.content[0].userId").value(b))
                .andExpect(jsonPath("$.content[1].userId").value(c))
                .andExpect(jsonPath("$.content[2].userId").value(a))
                .andExpect(jsonPath("$.content[1].nickname").value("씨"));
    }

    @Test
    void 팔로잉_목록은_최근에_팔로우한_순이고_그_사람이_팔로우하는_사람만_있다() throws Exception {
        long a = UserRows.insert(jdbc, "a@example.com", "에이");
        long b = UserRows.insert(jdbc, "b@example.com", "비");
        follow(targetId, b);
        follow(targetId, a);
        follow(a, targetId); // 팔로워 쪽은 팔로잉 목록에 없다

        followings(meId, targetId, null, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].userId").value(a))
                .andExpect(jsonPath("$.content[0].nickname").value("에이"))
                .andExpect(jsonPath("$.content[1].userId").value(b))
                .andExpect(jsonPath("$.hasNext").value(false));
    }

    @Test
    void isFollowing은_보는_사람이_그_사람을_팔로우_중인지다() throws Exception {
        long a = UserRows.insert(jdbc, "a@example.com", "에이");
        long b = UserRows.insert(jdbc, "b@example.com", "비");
        follow(a, targetId);
        follow(b, targetId);
        follow(meId, a);  // 나는 a만 팔로우
        follow(b, meId);  // b가 나를 팔로우하는 것은 상관없다

        followers(meId, targetId, null, null)
                .andExpect(jsonPath("$.content[0].userId").value(b))
                .andExpect(jsonPath("$.content[0].isFollowing").value(false))
                .andExpect(jsonPath("$.content[1].userId").value(a))
                .andExpect(jsonPath("$.content[1].isFollowing").value(true));

        // 같은 목록을 a가 보면 a 자신은 false, b는 a가 팔로우하지 않아서 false
        followers(a, targetId, null, null)
                .andExpect(jsonPath("$.content[0].isFollowing").value(false))
                .andExpect(jsonPath("$.content[1].isFollowing").value(false));
    }

    @Test
    void 팔로잉_목록에서도_isFollowing은_보는_사람_기준이다() throws Exception {
        long a = UserRows.insert(jdbc, "a@example.com", "에이");
        follow(targetId, a);
        follow(meId, a);

        followings(meId, targetId, null, null).andExpect(jsonPath("$.content[0].isFollowing").value(true));
    }

    @Test
    void 목록에_내가_있으면_나는_isFollowing_false다() throws Exception {
        follow(meId, targetId);

        followers(meId, targetId, null, null)
                .andExpect(jsonPath("$.content[0].userId").value(meId))
                .andExpect(jsonPath("$.content[0].isFollowing").value(false));
    }

    @Test
    void 내_목록도_같은_API로_본다() throws Exception {
        follow(targetId, meId);
        follow(meId, targetId);

        followers(meId, meId, null, null)
                .andExpect(jsonPath("$.content[0].userId").value(targetId))
                .andExpect(jsonPath("$.content[0].isFollowing").value(true));
        followings(meId, meId, null, null)
                .andExpect(jsonPath("$.content[0].userId").value(targetId))
                .andExpect(jsonPath("$.content[0].isFollowing").value(true));
    }

    @Test
    void 아무도_없으면_빈_목록이다() throws Exception {
        String empty = """
                { "content": [], "nextCursor": null, "hasNext": false }
                """;
        followers(meId, targetId, null, null).andExpect(status().isOk())
                .andExpect(content().json(empty, JsonCompareMode.STRICT));
        followings(meId, targetId, null, null).andExpect(status().isOk())
                .andExpect(content().json(empty, JsonCompareMode.STRICT));
    }

    // ---------- 차단 (PRD BR-25, 2026-12-21 결정) ----------

    @Test
    void 내가_차단한_사람과_나를_차단한_사람은_팔로워_목록에서_빠진다() throws Exception {
        long a = UserRows.insert(jdbc, "a@example.com", "에이");
        long blockedByMe = UserRows.insert(jdbc, "b@example.com", "차단함");
        long blockingMe = UserRows.insert(jdbc, "c@example.com", "차단당함");
        follow(a, targetId);
        follow(blockedByMe, targetId);
        follow(blockingMe, targetId);
        block(meId, blockedByMe);
        block(blockingMe, meId);

        followers(meId, targetId, null, null)
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].userId").value(a));

        // 차단과 상관없는 사람이 보면 다 보인다
        followers(a, targetId, null, null).andExpect(jsonPath("$.content.length()").value(3));
    }

    @Test
    void 차단_관계인_사람은_팔로잉_목록에서도_빠진다() throws Exception {
        long a = UserRows.insert(jdbc, "a@example.com", "에이");
        long b = UserRows.insert(jdbc, "b@example.com", "비");
        follow(targetId, a);
        follow(targetId, b);
        block(b, meId);

        followings(meId, targetId, null, null)
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].userId").value(a));
    }

    @Test
    void 차단으로_빠진_사람이_있어도_페이지_크기와_다음_여부가_맞다() throws Exception {
        long a = UserRows.insert(jdbc, "a@example.com", "에이");
        long blocked = UserRows.insert(jdbc, "b@example.com", "비");
        long c = UserRows.insert(jdbc, "c@example.com", "씨");
        follow(a, targetId);
        follow(blocked, targetId);
        follow(c, targetId);
        block(meId, blocked);

        followers(meId, targetId, null, "2")
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].userId").value(c))
                .andExpect(jsonPath("$.content[1].userId").value(a))
                .andExpect(jsonPath("$.hasNext").value(false))
                .andExpect(jsonPath("$.nextCursor").isEmpty());
    }

    @Test
    void 차단_관계인_상대의_목록도_볼_수_있다() throws Exception {
        long a = UserRows.insert(jdbc, "a@example.com", "에이");
        follow(a, targetId);
        follow(targetId, a);
        block(targetId, meId);

        followers(meId, targetId, null, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].userId").value(a));
        followings(meId, targetId, null, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].userId").value(a));
    }

    @Test
    void 차단을_풀면_다시_보인다() throws Exception {
        long a = UserRows.insert(jdbc, "a@example.com", "에이");
        follow(a, targetId);
        block(meId, a);
        followers(meId, targetId, null, null).andExpect(jsonPath("$.content").isEmpty());

        jdbc.update("delete from blocks where blocker_id = ? and blocked_id = ?", meId, a);

        followers(meId, targetId, null, null).andExpect(jsonPath("$.content[0].userId").value(a));
    }

    // ---------- 페이지 ----------

    @Test
    void 커서로_끝까지_넘기면_빠짐없이_한_번씩_나온다() throws Exception {
        List<Long> expected = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            long id = UserRows.insert(jdbc, "u" + i + "@example.com", "사람" + i);
            follow(id, targetId);
            expected.add(0, id); // 최근 순
        }

        List<Long> seen = new ArrayList<>();
        List<Boolean> hasNexts = new ArrayList<>();
        String cursor = null;
        do {
            String json = body(followers(meId, targetId, cursor, "2").andExpect(status().isOk()));
            List<Number> ids = JsonPath.read(json, "$.content[*].userId");
            ids.forEach(n -> seen.add(n.longValue()));
            cursor = JsonPath.read(json, "$.nextCursor");
            hasNexts.add(JsonPath.read(json, "$.hasNext"));
        } while (cursor != null);

        assertThat(seen).containsExactlyElementsOf(expected);
        assertThat(hasNexts).containsExactly(true, true, false);
    }

    @Test
    void 팔로잉_목록도_커서로_넘긴다() throws Exception {
        long a = UserRows.insert(jdbc, "a@example.com", "에이");
        long b = UserRows.insert(jdbc, "b@example.com", "비");
        follow(targetId, a);
        follow(targetId, b);

        String first = body(followings(meId, targetId, null, "1")
                .andExpect(jsonPath("$.content[0].userId").value(b))
                .andExpect(jsonPath("$.hasNext").value(true)));
        String cursor = JsonPath.read(first, "$.nextCursor");

        followings(meId, targetId, cursor, "1")
                .andExpect(jsonPath("$.content[0].userId").value(a))
                .andExpect(jsonPath("$.hasNext").value(false))
                .andExpect(jsonPath("$.nextCursor").isEmpty());
    }

    @Test
    void 딱_size만큼이면_다음이_없다() throws Exception {
        follow(meId, targetId);

        followers(meId, targetId, null, "1")
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.hasNext").value(false))
                .andExpect(jsonPath("$.nextCursor").isEmpty());
    }

    @Test
    void size는_기본_20이고_50까지_된다() throws Exception {
        for (int i = 0; i < 21; i++) {
            follow(UserRows.insert(jdbc, "s" + i + "@example.com", "사이즈" + i), targetId);
        }
        followers(meId, targetId, null, null)
                .andExpect(jsonPath("$.content.length()").value(20)).andExpect(jsonPath("$.hasNext").value(true));
        followers(meId, targetId, null, "50")
                .andExpect(jsonPath("$.content.length()").value(21)).andExpect(jsonPath("$.hasNext").value(false));
    }

    @Test
    void size가_1보다_작거나_50보다_크면_400_INVALID_REQUEST() throws Exception {
        for (String size : List.of("0", "-1", "51", "abc")) {
            followers(meId, targetId, null, size)
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
            followings(meId, targetId, null, size)
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        }
    }

    @Test
    void 서버가_만든_커서가_아니면_400_INVALID_REQUEST() throws Exception {
        followers(meId, targetId, "not-a-cursor!", null)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        followings(meId, targetId, "eyJpZCI6MH0", null) // {"id":0}
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    void 다른_목록의_커서를_써도_그_사람의_목록만_나온다() throws Exception {
        long a = UserRows.insert(jdbc, "a@example.com", "에이");
        follow(a, meId);
        follow(a, targetId);

        followers(meId, targetId, IdCursor.encode(Long.MAX_VALUE / 10), null)
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].userId").value(a));
    }

    // ---------- 실패와 권한 ----------

    @Test
    void 없는_사용자의_목록이면_404_USER_NOT_FOUND() throws Exception {
        followers(meId, 999_999L, null, null)
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
        followings(meId, 999_999L, null, null)
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
    }

    @Test
    void 경로의_userId가_숫자가_아니면_400_INVALID_REQUEST() throws Exception {
        mockMvc.perform(get("/v1/users/abc/followers").header("Authorization", bearer(meId)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        mockMvc.perform(get("/v1/users/abc/followings").header("Authorization", bearer(meId)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    void 토큰이_없으면_401_UNAUTHORIZED() throws Exception {
        mockMvc.perform(get("/v1/users/" + targetId + "/followers"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        mockMvc.perform(get("/v1/users/" + targetId + "/followings"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void 쿼리에_다른_viewer를_넣어도_isFollowing과_차단은_토큰의_회원_기준이다() throws Exception {
        long other = UserRows.insert(jdbc, "other@example.com", "다른사람");
        long a = UserRows.insert(jdbc, "a@example.com", "에이");
        follow(a, targetId);
        follow(other, a);
        block(meId, a);

        mockMvc.perform(get("/v1/users/" + targetId + "/followers").header("Authorization", bearer(other))
                        .param("viewerId", String.valueOf(meId)).param("userId", String.valueOf(meId)))
                .andExpect(jsonPath("$.content[0].userId").value(a))
                .andExpect(jsonPath("$.content[0].isFollowing").value(true));
    }

    private void follow(long follower, long followee) {
        jdbc.update("insert into follows (follower_id, followee_id, followed_at) values (?, ?, '2026-12-21 00:00:00')",
                follower, followee);
    }

    private void block(long blocker, long blocked) {
        jdbc.update("insert into blocks (blocker_id, blocked_id, blocked_at) values (?, ?, '2026-12-21 00:00:00')",
                blocker, blocked);
    }

    private ResultActions followers(long viewer, long userId, String cursor, String size) throws Exception {
        return list("/v1/users/" + userId + "/followers", viewer, cursor, size);
    }

    private ResultActions followings(long viewer, long userId, String cursor, String size) throws Exception {
        return list("/v1/users/" + userId + "/followings", viewer, cursor, size);
    }

    private ResultActions list(String path, long viewer, String cursor, String size) throws Exception {
        var request = get(path).header("Authorization", bearer(viewer));
        if (cursor != null) {
            request.param("cursor", cursor);
        }
        if (size != null) {
            request.param("size", size);
        }
        return mockMvc.perform(request);
    }

    private String bearer(long userId) {
        return "Bearer " + tokenProvider.issueAccess(userId).value();
    }

    private static String body(ResultActions actions) throws Exception {
        return actions.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }
}
