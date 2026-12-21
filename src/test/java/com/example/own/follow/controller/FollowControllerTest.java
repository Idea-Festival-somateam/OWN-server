package com.example.own.follow.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.support.UserRows;
import java.sql.Timestamp;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** contracts/api/02-profile.md의 POST·DELETE /v1/users/{userId}/follow (PRD FR-PROF-06, BR-27, BR-25). */
@SpringBootTest
@Transactional
class FollowControllerTest {

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    JwtTokenProvider tokenProvider;

    MockMvc mockMvc;
    long meId;
    long targetId;
    long thirdId;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        meId = UserRows.insert(jdbc, "me@example.com", "나");
        targetId = UserRows.insert(jdbc, "smash@example.com", "스매시");
        thirdId = UserRows.insert(jdbc, "third@example.com", "셋째");
    }

    private ResultActions send(MockHttpServletRequestBuilder request, long asUser) throws Exception {
        return mockMvc.perform(request.header("Authorization", "Bearer " + tokenProvider.issueAccess(asUser).value()));
    }

    private ResultActions follow(long asUser, long target) throws Exception {
        return send(post("/v1/users/" + target + "/follow"), asUser);
    }

    private ResultActions unfollow(long asUser, long target) throws Exception {
        return send(delete("/v1/users/" + target + "/follow"), asUser);
    }

    private int follows(long follower, long followee) {
        return jdbc.queryForObject("select count(*) from follows where follower_id = ? and followee_id = ?",
                Integer.class, follower, followee);
    }

    private void insertFollow(long follower, long followee) {
        jdbc.update("insert into follows (follower_id, followee_id, followed_at) values (?, ?, ?)",
                follower, followee, Timestamp.from(Instant.parse("2026-12-20T00:00:00Z")));
    }

    private void insertBlock(long blocker, long blocked) {
        jdbc.update("insert into blocks (blocker_id, blocked_id, blocked_at) values (?, ?, ?)",
                blocker, blocked, Timestamp.from(Instant.parse("2026-12-20T00:00:00Z")));
    }

    private void assertRejected(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }

    // ---------- POST /v1/users/{userId}/follow ----------

    @Test
    void 팔로우하면_200과_상대의_팔로워_수를_준다() throws Exception {
        insertFollow(thirdId, targetId);

        follow(meId, targetId)
                .andExpect(status().isOk())
                .andExpect(content().json("{\"userId\":" + targetId + ",\"following\":true,\"followerCount\":2}",
                        JsonCompareMode.STRICT));

        assertThat(follows(meId, targetId)).isEqualTo(1);
    }

    @Test
    void 이미_팔로우_중이면_같은_결과이고_한_줄만_남는다() throws Exception {
        follow(meId, targetId).andExpect(status().isOk());

        follow(meId, targetId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.following").value(true))
                .andExpect(jsonPath("$.followerCount").value(1));

        assertThat(follows(meId, targetId)).isEqualTo(1);
    }

    @Test
    void 팔로우는_한쪽_방향이다_상대가_나를_팔로우하지는_않는다() throws Exception {
        follow(meId, targetId).andExpect(status().isOk());

        assertThat(follows(targetId, meId)).isZero();
    }

    @Test
    void 서로_팔로우할_수_있다() throws Exception {
        follow(meId, targetId).andExpect(status().isOk());
        follow(targetId, meId).andExpect(status().isOk()).andExpect(jsonPath("$.followerCount").value(1));

        assertThat(follows(meId, targetId)).isEqualTo(1);
        assertThat(follows(targetId, meId)).isEqualTo(1);
    }

    @Test
    void 자기_자신은_400_CANNOT_FOLLOW_SELF() throws Exception {
        assertRejected(follow(meId, meId), 400, "CANNOT_FOLLOW_SELF");
        assertThat(follows(meId, meId)).isZero();
    }

    @Test
    void 없는_사용자는_404_USER_NOT_FOUND() throws Exception {
        assertRejected(follow(meId, targetId + 9999), 404, "USER_NOT_FOUND");
    }

    @Test
    void 토큰의_회원이_DB에_없으면_404_USER_NOT_FOUND() throws Exception {
        long gone = UserRows.insert(jdbc, "gone@example.com", "사라짐");
        String token = "Bearer " + tokenProvider.issueAccess(gone).value();
        jdbc.update("delete from users where id = ?", gone);

        mockMvc.perform(post("/v1/users/" + targetId + "/follow").header("Authorization", token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
    }

    @Test
    void 내가_차단한_사람은_403_BLOCKED_USER() throws Exception {
        insertBlock(meId, targetId);

        assertRejected(follow(meId, targetId), 403, "BLOCKED_USER");
        assertThat(follows(meId, targetId)).isZero();
    }

    @Test
    void 나를_차단한_사람도_403_BLOCKED_USER() throws Exception {
        insertBlock(targetId, meId);

        assertRejected(follow(meId, targetId), 403, "BLOCKED_USER");
        assertThat(follows(meId, targetId)).isZero();
    }

    @Test
    void 자기_자신이면_차단_여부보다_CANNOT_FOLLOW_SELF가_먼저다() throws Exception {
        assertRejected(follow(meId, meId), 400, "CANNOT_FOLLOW_SELF");
    }

    @Test
    void 차단을_풀면_다시_팔로우할_수_있다() throws Exception {
        send(post("/v1/blocks").contentType(MediaType.APPLICATION_JSON).content("{\"userId\":" + targetId + "}"), meId)
                .andExpect(status().isCreated());
        assertRejected(follow(meId, targetId), 403, "BLOCKED_USER");

        send(delete("/v1/blocks/" + targetId), meId).andExpect(status().isNoContent());

        follow(meId, targetId).andExpect(status().isOk()).andExpect(jsonPath("$.following").value(true));
    }

    @Test
    void 토큰이_없으면_401() throws Exception {
        mockMvc.perform(post("/v1/users/" + targetId + "/follow"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        assertThat(follows(meId, targetId)).isZero();
    }

    @Test
    void 사용자_번호가_숫자가_아니면_400_INVALID_REQUEST() throws Exception {
        assertRejected(send(post("/v1/users/abc/follow"), meId), 400, "INVALID_REQUEST");
    }

    @Test
    void 팔로우하는_사람은_토큰의_사용자다_본문의_사용자_ID는_무시한다() throws Exception {
        send(post("/v1/users/" + targetId + "/follow").contentType(MediaType.APPLICATION_JSON)
                .content("{\"followerId\":" + thirdId + "}"), meId).andExpect(status().isOk());

        assertThat(follows(meId, targetId)).isEqualTo(1);
        assertThat(follows(thirdId, targetId)).isZero();
    }

    // ---------- DELETE /v1/users/{userId}/follow ----------

    @Test
    void 팔로우를_취소하면_200과_줄어든_팔로워_수를_준다() throws Exception {
        insertFollow(meId, targetId);
        insertFollow(thirdId, targetId);

        unfollow(meId, targetId)
                .andExpect(status().isOk())
                .andExpect(content().json("{\"userId\":" + targetId + ",\"following\":false,\"followerCount\":1}",
                        JsonCompareMode.STRICT));

        assertThat(follows(meId, targetId)).isZero();
        assertThat(follows(thirdId, targetId)).isEqualTo(1);
    }

    @Test
    void 팔로우하지_않은_상대를_취소해도_같은_결과() throws Exception {
        unfollow(meId, targetId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.following").value(false))
                .andExpect(jsonPath("$.followerCount").value(0));
    }

    @Test
    void 취소는_내_팔로우만_지운다_상대가_나를_팔로우한_것은_남는다() throws Exception {
        insertFollow(meId, targetId);
        insertFollow(targetId, meId);

        unfollow(meId, targetId).andExpect(status().isOk());

        assertThat(follows(meId, targetId)).isZero();
        assertThat(follows(targetId, meId)).isEqualTo(1);
    }

    @Test
    void 차단_관계여도_취소는_된다() throws Exception {
        insertFollow(meId, targetId);
        insertBlock(targetId, meId);

        unfollow(meId, targetId).andExpect(status().isOk()).andExpect(jsonPath("$.following").value(false));
        assertThat(follows(meId, targetId)).isZero();
    }

    @Test
    void 취소도_토큰이_없으면_401() throws Exception {
        insertFollow(meId, targetId);

        mockMvc.perform(delete("/v1/users/" + targetId + "/follow")).andExpect(status().isUnauthorized());
        assertThat(follows(meId, targetId)).isEqualTo(1);
    }

    // ---------- 차단하면 서로의 팔로우가 끊긴다 (BR-25) ----------

    @Test
    void 차단하면_양쪽_팔로우가_모두_끊긴다() throws Exception {
        insertFollow(meId, targetId);
        insertFollow(targetId, meId);
        insertFollow(thirdId, targetId);

        send(post("/v1/blocks").contentType(MediaType.APPLICATION_JSON).content("{\"userId\":" + targetId + "}"), meId)
                .andExpect(status().isCreated());

        assertThat(follows(meId, targetId)).isZero();
        assertThat(follows(targetId, meId)).isZero();
        assertThat(follows(thirdId, targetId)).as("다른 사람의 팔로우는 그대로").isEqualTo(1);
    }

    @Test
    void 이미_차단한_상대를_다시_차단해도_남은_팔로우가_끊긴다() throws Exception {
        insertBlock(meId, targetId);
        insertFollow(targetId, meId);

        send(post("/v1/blocks").contentType(MediaType.APPLICATION_JSON).content("{\"userId\":" + targetId + "}"), meId)
                .andExpect(status().isCreated());

        assertThat(follows(targetId, meId)).isZero();
    }

    @Test
    void 차단을_풀어도_끊긴_팔로우는_돌아오지_않는다() throws Exception {
        insertFollow(meId, targetId);
        send(post("/v1/blocks").contentType(MediaType.APPLICATION_JSON).content("{\"userId\":" + targetId + "}"), meId)
                .andExpect(status().isCreated());

        send(delete("/v1/blocks/" + targetId), meId).andExpect(status().isNoContent());

        assertThat(follows(meId, targetId)).isZero();
    }
}
