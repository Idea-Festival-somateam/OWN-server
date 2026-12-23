package com.example.own.participation.controller;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.participation.domain.Participation;
import com.example.own.participation.repository.ParticipationRepository;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostConditions;
import com.example.own.post.repository.PostRepository;
import com.example.own.support.GwangjuRegions;
import com.example.own.support.UserRows;
import com.example.own.user.domain.Sport;
import jakarta.persistence.EntityManager;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** contracts/api/03-posts.md의 GET /v1/posts/{postId}/participants, PRD FR-JOIN-06, BR-16. */
@SpringBootTest
@Transactional
class ParticipantListControllerTest {

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    JwtTokenProvider tokenProvider;

    @Autowired
    PostRepository posts;

    @Autowired
    ParticipationRepository participations;

    @Autowired
    EntityManager em;

    MockMvc mvc;
    long authorId;
    long postId;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        authorId = UserRows.insert(jdbc, "셔틀콕");
        Instant start = Instant.now().plus(Duration.ofDays(2));
        Post post = Post.create(authorId, "주말 배드민턴 초보 모임", Sport.BADMINTON, null, GwangjuRegions.BUK_GU, "운암동 국민체육센터",
                start, start.plus(Duration.ofHours(2)), null, 6, PostConditions.NONE, List.of(), "라켓 빌려드려요.", Instant.now());
        postId = posts.saveAndFlush(post).getId();
        em.clear();
    }

    private long confirm(String email, String nickname) {
        long user = UserRows.insert(jdbc, nickname);
        participations.saveAndFlush(Participation.confirm(postId, user, Instant.now()));
        em.flush();
        jdbc.update("update posts set confirmed_count = confirmed_count + 1 where id = ?", postId);
        em.clear();
        return user;
    }

    @Test
    void 로그인_없이도_볼_수_있고_작성자가_맨_앞이다() throws Exception {
        long second = confirm("second@example.com", "스매시");

        mvc.perform(get("/v1/posts/" + postId + "/participants"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].userId").value(authorId))
                .andExpect(jsonPath("$[0].nickname").value("셔틀콕"))
                .andExpect(jsonPath("$[0].isAuthor").value(true))
                .andExpect(jsonPath("$[1].userId").value(second))
                .andExpect(jsonPath("$[1].nickname").value("스매시"))
                .andExpect(jsonPath("$[1].isAuthor").value(false));
    }

    @Test
    void 확정_참가자는_신청한_순서대로_나온다() throws Exception {
        long a = confirm("a@example.com", "첫째");
        long b = confirm("b@example.com", "둘째");
        long c = confirm("c@example.com", "셋째");

        mvc.perform(get("/v1/posts/" + postId + "/participants"))
                .andExpect(jsonPath("$", hasSize(4)))
                .andExpect(jsonPath("$[1].userId").value(a))
                .andExpect(jsonPath("$[2].userId").value(b))
                .andExpect(jsonPath("$[3].userId").value(c));
    }

    @Test
    void 참가자가_없으면_작성자만_나온다() throws Exception {
        mvc.perform(get("/v1/posts/" + postId + "/participants"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].isAuthor").value(true));
    }

    @Test
    void 취소한_참가자는_목록에서_빠진다() throws Exception {
        long user = confirm("gone@example.com", "떠난사람");
        Participation p = participations.findByPostIdAndUserIdAndStatus(postId, user,
                com.example.own.participation.domain.ParticipationStatus.CONFIRMED).orElseThrow();
        p.cancel(Instant.now());
        participations.saveAndFlush(p);
        em.clear();

        mvc.perform(get("/v1/posts/" + postId + "/participants"))
                .andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    void 취소_뒤_다시_신청한_사람은_한_번만_나온다() throws Exception {
        long user = confirm("again@example.com", "다시온사람");
        Participation old = participations.findByPostIdAndUserIdAndStatus(postId, user,
                com.example.own.participation.domain.ParticipationStatus.CONFIRMED).orElseThrow();
        old.cancel(Instant.now());
        participations.saveAndFlush(old);
        participations.saveAndFlush(Participation.confirm(postId, user, Instant.now()));
        em.clear();

        mvc.perform(get("/v1/posts/" + postId + "/participants"))
                .andExpect(jsonPath("$", hasSize(2)));
    }

    @Test
    void 최소_정보만_준다_성별_나이_이메일_활동_지역은_없다() throws Exception {
        confirm("minimal@example.com", "최소정보");

        mvc.perform(get("/v1/posts/" + postId + "/participants"))
                .andExpect(jsonPath("$[1].gender").doesNotExist())
                .andExpect(jsonPath("$[1].birthDate").doesNotExist())
                .andExpect(jsonPath("$[1].age").doesNotExist())
                .andExpect(jsonPath("$[1].email").doesNotExist())
                .andExpect(jsonPath("$[1].regions").doesNotExist())
                .andExpect(jsonPath("$[1].passwordHash").doesNotExist());
    }

    @Test
    void 모집_취소된_글과_종료된_글도_참가자를_볼_수_있다() throws Exception {
        confirm("x@example.com", "참가자");
        for (String status : new String[] {"CANCELLED", "ENDED", "CLOSED"}) {
            em.flush();
            jdbc.update("update posts set status = ? where id = ?", status, postId);
            em.clear();

            mvc.perform(get("/v1/posts/" + postId + "/participants"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(2)));
        }
    }

    @Test
    void 로그인한_사람이_봐도_같은_목록이다() throws Exception {
        confirm("y@example.com", "참가자");
        long viewer = UserRows.insert(jdbc, "구경꾼");

        mvc.perform(get("/v1/posts/" + postId + "/participants")
                        .header("Authorization", "Bearer " + tokenProvider.issueAccess(viewer).value()))
                .andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(2)));
    }

    @Test
    void 없는_글이면_404_POST_NOT_FOUND() throws Exception {
        mvc.perform(get("/v1/posts/" + (postId + 9999) + "/participants"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("POST_NOT_FOUND"));
    }

    @Test
    void 삭제된_글이면_404_POST_NOT_FOUND() throws Exception {
        posts.deleteById(postId);
        posts.flush();
        em.clear();

        mvc.perform(get("/v1/posts/" + postId + "/participants"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("POST_NOT_FOUND"));
    }

    @Test
    void 잘못된_토큰이면_공개_API여도_401() throws Exception {
        mvc.perform(get("/v1/posts/" + postId + "/participants").header("Authorization", "Bearer not-a-token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void 글_번호가_숫자가_아니면_400_INVALID_REQUEST() throws Exception {
        mvc.perform(get("/v1/posts/abc/participants"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    void 상세_조회의_참가자_목록과_같다() throws Exception {
        confirm("z@example.com", "참가자");
        String list = mvc.perform(get("/v1/posts/" + postId + "/participants")).andReturn().getResponse().getContentAsString();
        String detail = mvc.perform(get("/v1/posts/" + postId)).andReturn().getResponse().getContentAsString();

        for (String field : List.of("userId", "nickname", "profileImageUrl", "isAuthor")) {
            org.assertj.core.api.Assertions.assertThat(com.jayway.jsonpath.JsonPath.<Object>read(detail, "$.participants[*]." + field))
                    .isEqualTo(com.jayway.jsonpath.JsonPath.<Object>read(list, "$[*]." + field));
        }
    }
}
