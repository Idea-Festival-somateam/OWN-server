package com.example.own.participation.controller;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.event.EventPublisher;
import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostConditions;
import com.example.own.post.repository.PostRepository;
import com.example.own.support.UserRows;
import com.example.own.user.domain.Level;
import com.example.own.user.domain.Region;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** 참가 신청의 수준 조건을 가짜 없이 프로필의 실제 관심 종목 수준으로 확인한다 (PRD BR-02). */
@SpringBootTest
@Transactional
class ParticipationJoinWithProfileTest {

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    JwtTokenProvider tokenProvider;

    @Autowired
    PostRepository posts;

    @Autowired
    EntityManager em;

    @MockitoBean
    EventPublisher events;

    MockMvc mvc;
    long authorId;
    long postId;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        authorId = UserRows.insert(jdbc, "author@example.com", "셔틀콕");
        Instant start = Instant.now().plus(Duration.ofDays(2));
        // 배드민턴 초급~중급만
        Post post = Post.create(authorId, "초급 중급 모임", Sport.BADMINTON, null, Region.BUK_GU, "장소", start,
                start.plus(Duration.ofHours(2)), null, 6, new PostConditions(Level.BEGINNER, Level.INTERMEDIATE, null, null, null),
                List.of(), "설명", Instant.now());
        postId = posts.saveAndFlush(post).getId();
        em.clear();
    }

    private long userWith(String email, Sport sport, String sportOther, Level level) {
        long id = UserRows.insert(jdbc, email, email.substring(0, email.indexOf('@')));
        if (sport != null) {
            jdbc.update("insert into user_sports (display_order, user_id, sport, sport_other, sport_level) values (0, ?, ?, ?, ?)",
                    id, sport.name(), sportOther, level.name());
        }
        em.clear();
        return id;
    }

    private ResultActions join(long user) throws Exception {
        return mvc.perform(post("/v1/posts/" + postId + "/participations")
                .header("Authorization", "Bearer " + tokenProvider.issueAccess(user).value()));
    }

    @Test
    void 프로필의_수준이_조건_범위_안이면_신청할_수_있다() throws Exception {
        join(userWith("in@example.com", Sport.BADMINTON, null, Level.INTERMEDIATE)).andExpect(status().isCreated());
    }

    @Test
    void 프로필의_수준이_조건_범위_밖이면_403_level_OUT_OF_RANGE() throws Exception {
        join(userWith("out@example.com", Sport.BADMINTON, null, Level.ADVANCED))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CONDITION_NOT_MET"))
                .andExpect(jsonPath("$.details[0].field").value("level"))
                .andExpect(jsonPath("$.details[0].reason").value("OUT_OF_RANGE"));
    }

    @Test
    void 그_종목_수준을_정하지_않았으면_409_LEVEL_NOT_SET() throws Exception {
        join(userWith("none@example.com", Sport.TENNIS, null, Level.BEGINNER))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("LEVEL_NOT_SET"));
        join(userWith("empty@example.com", null, null, null))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("LEVEL_NOT_SET"));
    }

    @Test
    void 상세_조회의_신청_가능_여부도_프로필_수준으로_계산한다() throws Exception {
        long ok = userWith("ok@example.com", Sport.BADMINTON, null, Level.BEGINNER);
        long tooHigh = userWith("high@example.com", Sport.BADMINTON, null, Level.ADVANCED);
        long unset = userWith("unset@example.com", null, null, null);

        for (long[] pair : new long[][] {{ok, 1}, {tooHigh, 2}, {unset, 3}}) {
            ResultActions result = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/v1/posts/" + postId)
                    .header("Authorization", "Bearer " + tokenProvider.issueAccess(pair[0]).value())).andExpect(status().isOk());
            if (pair[1] == 1) {
                result.andExpect(jsonPath("$.joinable.available").value(true));
            } else if (pair[1] == 2) {
                result.andExpect(jsonPath("$.joinable.reason").value("CONDITION_NOT_MET"));
            } else {
                result.andExpect(jsonPath("$.joinable.reason").value("LEVEL_NOT_SET"));
            }
        }
    }
}
