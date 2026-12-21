package com.example.own.post.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.post.domain.ClosedReason;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostConditions;
import com.example.own.post.domain.PostStatus;
import com.example.own.post.repository.PostRepository;
import com.example.own.support.UserRows;
import com.example.own.user.domain.Gender;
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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** contracts/api/03-posts.md의 PATCH /v1/posts/{postId}, PRD BR-02, BR-06, 6장 전이표. */
@SpringBootTest(properties = "own.s3.bucket=own-test")
@Transactional
class PostEditControllerTest {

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

    MockMvc mvc;
    long authorId;
    long otherId;
    long postId;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        authorId = UserRows.insert(jdbc, "author@example.com", "셔틀콕");
        otherId = UserRows.insert(jdbc, "other@example.com", "스매시");
        postId = savePost();
    }

    private String img(int n) {
        return "https://own-test.s3.ap-northeast-2.amazonaws.com/post/" + authorId + "_" + n + ".jpg";
    }

    /** 정원 6, 확정 1, 조건(초급~중급, 여성, 20~29세), 사진 2장. 마감은 내일, 시작은 이틀 뒤. */
    private long savePost() {
        Instant start = Instant.now().plus(Duration.ofDays(2));
        Post post = Post.create(authorId, "주말 배드민턴 초보 모임", Sport.BADMINTON, null, Region.BUK_GU, "운암동 국민체육센터",
                start, start.plus(Duration.ofHours(2)), Instant.now().plus(Duration.ofDays(1)), 6,
                new PostConditions(Level.BEGINNER, Level.INTERMEDIATE, Gender.FEMALE, 20, 29),
                List.of(img(1), img(2)), "라켓 빌려드려요.", Instant.now());
        long id = posts.saveAndFlush(post).getId();
        em.clear();
        return id;
    }

    private void sql(String sql, Object... args) {
        em.flush();
        jdbc.update(sql, args);
        em.clear();
    }

    private Post reload() {
        em.flush();
        em.clear();
        return posts.findById(postId).orElseThrow();
    }

    private ResultActions edit(String json) throws Exception {
        return edit(json, authorId);
    }

    private ResultActions edit(String json, long asUser) throws Exception {
        return mvc.perform(patch("/v1/posts/" + postId)
                .header("Authorization", "Bearer " + tokenProvider.issueAccess(asUser).value())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private void assertRejected(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }

    // --- 필드 수정 ---

    @Test
    void 제목과_설명을_바꾸면_200과_바뀐_PostDetail을_준다() throws Exception {
        edit("{\"title\": \"새 제목\", \"description\": \"새 설명\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.postId").value(postId))
                .andExpect(jsonPath("$.title").value("새 제목"))
                .andExpect(jsonPath("$.description").value("새 설명"));

        Post saved = reload();
        assertThat(saved.getTitle()).isEqualTo("새 제목");
        assertThat(saved.getDescription()).isEqualTo("새 설명");
    }

    @Test
    void 보낸_필드만_바뀌고_나머지는_그대로다() throws Exception {
        edit("{\"title\": \"새 제목\"}").andExpect(status().isOk());

        Post saved = reload();
        assertThat(saved.getTitle()).isEqualTo("새 제목");
        assertThat(saved.getDescription()).isEqualTo("라켓 빌려드려요.");
        assertThat(saved.getCapacity()).isEqualTo(6);
        assertThat(saved.getConditions().levelMin()).isEqualTo(Level.BEGINNER);
        assertThat(saved.getImageUrls()).containsExactly(img(1), img(2));
    }

    @Test
    void 빈_본문이면_아무것도_바뀌지_않고_200이다() throws Exception {
        edit("{}").andExpect(status().isOk()).andExpect(jsonPath("$.title").value("주말 배드민턴 초보 모임"));

        assertThat(reload().getCapacity()).isEqualTo(6);
    }

    @Test
    void 일정과_장소와_종목은_여기서_바뀌지_않는다() throws Exception {
        edit("{\"place\": \"다른 곳\", \"sport\": \"SOCCER\", \"startAt\": \"2030-01-01T00:00:00+09:00\"}")
                .andExpect(status().isOk());

        Post saved = reload();
        assertThat(saved.getPlace()).isEqualTo("운암동 국민체육센터");
        assertThat(saved.getSport()).isEqualTo(Sport.BADMINTON);
    }

    @Test
    void 참가_조건은_통째로_바뀌고_보내지_않은_값은_없어진다() throws Exception {
        edit("{\"conditions\": {\"levelMin\": \"INTERMEDIATE\"}}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.conditions.levelMin").value("INTERMEDIATE"))
                .andExpect(jsonPath("$.conditions.levelMax").doesNotExist())
                .andExpect(jsonPath("$.conditions.gender").doesNotExist())
                .andExpect(jsonPath("$.conditions.ageMin").doesNotExist());

        assertThat(reload().getConditions()).isEqualTo(new PostConditions(Level.INTERMEDIATE, null, null, null, null));
    }

    @Test
    void 조건_값을_모두_null로_보내면_조건이_없어진다() throws Exception {
        edit("{\"conditions\": {\"levelMin\": null, \"levelMax\": null, \"gender\": null, \"ageMin\": null, \"ageMax\": null}}")
                .andExpect(status().isOk());

        assertThat(reload().getConditions()).isEqualTo(PostConditions.NONE);
    }

    @Test
    void 조건을_바꿔도_확정_인원은_그대로다() throws Exception {
        sql("update posts set confirmed_count = 3 where id = ?", postId);

        edit("{\"conditions\": {\"gender\": \"MALE\"}}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.confirmedCount").value(3))
                .andExpect(jsonPath("$.status").value("OPEN"));
    }

    @Test
    void 수준_범위가_거꾸로면_INVALID_CONDITION이고_바뀌지_않는다() throws Exception {
        assertRejected(edit("{\"title\": \"바뀌면 안 됨\", \"conditions\": {\"levelMin\": \"ADVANCED\", \"levelMax\": \"ENTRY\"}}"),
                400, "INVALID_CONDITION");

        assertThat(reload().getTitle()).isEqualTo("주말 배드민턴 초보 모임");
    }

    @Test
    void 나이_범위가_거꾸로면_INVALID_CONDITION() throws Exception {
        assertRejected(edit("{\"conditions\": {\"ageMin\": 40, \"ageMax\": 30}}"), 400, "INVALID_CONDITION");
    }

    @Test
    void 사진은_통째로_바뀌고_빈_배열이면_모두_없어진다() throws Exception {
        edit("{\"imageUrls\": [\"" + img(9) + "\"]}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.imageUrls", hasSize(1)))
                .andExpect(jsonPath("$.thumbnailUrl").value(img(9)));
        assertThat(reload().getImageUrls()).containsExactly(img(9));

        edit("{\"imageUrls\": []}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.imageUrls", hasSize(0)))
                .andExpect(jsonPath("$.thumbnailUrl").doesNotExist());
        assertThat(reload().getImageUrls()).isEmpty();
    }

    @Test
    void 사진이_4장이면_TOO_MANY_IMAGES이고_바뀌지_않는다() throws Exception {
        assertRejected(edit("{\"imageUrls\": [\"" + img(1) + "\",\"" + img(2) + "\",\"" + img(3) + "\",\"" + img(4) + "\"]}"),
                400, "TOO_MANY_IMAGES");

        assertThat(reload().getImageUrls()).hasSize(2);
    }

    @Test
    void 외부_주소나_다른_사람의_사진_주소는_INVALID_REQUEST이고_바뀌지_않는다() throws Exception {
        assertRejected(edit("{\"imageUrls\": [\"https://tracker.example/p.gif\"]}"), 400, "INVALID_REQUEST");
        String others = "https://own-test.s3.ap-northeast-2.amazonaws.com/post/" + otherId + "_1.jpg";
        assertRejected(edit("{\"imageUrls\": [\"" + others + "\"]}"), 400, "INVALID_REQUEST");
        assertThat(reload().getImageUrls()).containsExactly(img(1), img(2));
    }

    @Test
    void 빈_문자열_사진이_많아도_오류_detail은_늘어나지_않는다() throws Exception {
        String blanks = String.join(",", java.util.Collections.nCopies(5000, "\"\""));
        edit("{\"imageUrls\": [" + blanks + "]}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TOO_MANY_IMAGES"))
                .andExpect(jsonPath("$.details", hasSize(0)));
    }

    @Test
    void 여러_줄_설명으로도_수정할_수_있다() throws Exception {
        edit("{\"description\": \"라켓 빌려드려요.\\n주차 가능\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value("라켓 빌려드려요.\n주차 가능"));
        assertThat(reload().getDescription()).isEqualTo("라켓 빌려드려요.\n주차 가능");
    }

    @Test
    void 제목이_41자이거나_공백뿐이면_INVALID_REQUEST() throws Exception {
        assertRejected(edit("{\"title\": \"" + "가".repeat(41) + "\"}"), 400, "INVALID_REQUEST");
        assertRejected(edit("{\"title\": \"  \"}"), 400, "INVALID_REQUEST");
        assertRejected(edit("{\"title\": \"\"}"), 400, "INVALID_REQUEST");
    }

    @Test
    void 설명이_1001자이거나_공백뿐이면_INVALID_REQUEST() throws Exception {
        assertRejected(edit("{\"description\": \"" + "가".repeat(1001) + "\"}"), 400, "INVALID_REQUEST");
        assertRejected(edit("{\"description\": \" \"}"), 400, "INVALID_REQUEST");
    }

    @Test
    void 제목_40자_설명_1000자는_바꿀_수_있다() throws Exception {
        edit("{\"title\": \"" + "가".repeat(40) + "\", \"description\": \"" + "나".repeat(1000) + "\"}")
                .andExpect(status().isOk());
    }

    // --- 정원과 상태 전이 (PRD 6장) ---

    @Test
    void 정원을_늘려도_모집_중이면_그대로_모집_중이다() throws Exception {
        edit("{\"capacity\": 8}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.capacity").value(8))
                .andExpect(jsonPath("$.status").value("OPEN"));
    }

    @Test
    void 모집_중에_정원을_확정_인원과_같게_줄이면_모집_완료_정원() throws Exception {
        sql("update posts set confirmed_count = 3 where id = ?", postId);

        edit("{\"capacity\": 3}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.capacity").value(3))
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.closedReason").value("CAPACITY"));

        Post saved = reload();
        assertThat(saved.getStatus()).isEqualTo(PostStatus.CLOSED);
        assertThat(saved.getClosedReason()).isEqualTo(ClosedReason.CAPACITY);
    }

    @Test
    void 정원을_확정_인원보다_적게_줄이면_CAPACITY_BELOW_CONFIRMED이고_바뀌지_않는다() throws Exception {
        sql("update posts set confirmed_count = 3 where id = ?", postId);

        assertRejected(edit("{\"title\": \"바뀌면 안 됨\", \"capacity\": 2}"), 409, "CAPACITY_BELOW_CONFIRMED");

        Post saved = reload();
        assertThat(saved.getCapacity()).isEqualTo(6);
        assertThat(saved.getTitle()).isEqualTo("주말 배드민턴 초보 모임");
        assertThat(saved.getStatus()).isEqualTo(PostStatus.OPEN);
    }

    @Test
    void 모집_완료_정원에서_정원을_늘려_자리가_생기면_마감_전이므로_모집_중이_된다() throws Exception {
        sql("update posts set confirmed_count = 6, status = 'CLOSED', closed_reason = 'CAPACITY' where id = ?", postId);

        edit("{\"capacity\": 8}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.closedReason").doesNotExist());

        assertThat(reload().getStatus()).isEqualTo(PostStatus.OPEN);
    }

    @Test
    void 모집_완료_정원에서_정원을_그대로_두거나_확정_인원과_같으면_모집_완료가_유지된다() throws Exception {
        sql("update posts set confirmed_count = 6, status = 'CLOSED', closed_reason = 'CAPACITY' where id = ?", postId);

        edit("{\"capacity\": 6}").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CLOSED"));
        edit("{\"title\": \"제목만\"}").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CLOSED"));
    }

    @Test
    void 모집_완료_정원이어도_마감_시간이_지났으면_자리가_나도_모집_중이_되지_않는다() throws Exception {
        sql("update posts set confirmed_count = 6, status = 'CLOSED', closed_reason = 'CAPACITY', deadline_at = ? where id = ?",
                java.sql.Timestamp.from(Instant.now().minusSeconds(60)), postId);

        edit("{\"capacity\": 8}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.closedReason").value("CAPACITY"));
    }

    @Test
    void 모집_완료_마감은_정원을_늘려도_모집_중이_되지_않는다() throws Exception {
        sql("update posts set confirmed_count = 3, status = 'CLOSED', closed_reason = 'DEADLINE' where id = ?", postId);

        edit("{\"capacity\": 10}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.capacity").value(10))
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.closedReason").value("DEADLINE"));
    }

    @Test
    void 정원이_2에서_50_밖이면_INVALID_CAPACITY() throws Exception {
        assertRejected(edit("{\"capacity\": 1}"), 400, "INVALID_CAPACITY");
        assertRejected(edit("{\"capacity\": 51}"), 400, "INVALID_CAPACITY");
        assertRejected(edit("{\"capacity\": 0}"), 400, "INVALID_CAPACITY");
        edit("{\"capacity\": 50}").andExpect(status().isOk());
    }

    // --- 권한과 수정할 수 없는 글 ---

    @Test
    void 작성자가_아니면_403_NOT_POST_AUTHOR이고_바뀌지_않는다() throws Exception {
        assertRejected(edit("{\"title\": \"남의 글\"}", otherId), 403, "NOT_POST_AUTHOR");

        assertThat(reload().getTitle()).isEqualTo("주말 배드민턴 초보 모임");
    }

    @Test
    void 토큰이_없으면_401() throws Exception {
        mvc.perform(patch("/v1/posts/" + postId).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void 없는_글이면_404_POST_NOT_FOUND() throws Exception {
        mvc.perform(patch("/v1/posts/" + (postId + 9999))
                        .header("Authorization", "Bearer " + tokenProvider.issueAccess(authorId).value())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("POST_NOT_FOUND"));
    }

    @Test
    void 모집_취소된_글은_409_POST_NOT_EDITABLE() throws Exception {
        sql("update posts set status = 'CANCELLED' where id = ?", postId);

        assertRejected(edit("{\"title\": \"바뀌면 안 됨\"}"), 409, "POST_NOT_EDITABLE");
        assertThat(reload().getTitle()).isEqualTo("주말 배드민턴 초보 모임");
    }

    @Test
    void 종료된_글은_409_POST_NOT_EDITABLE() throws Exception {
        sql("update posts set status = 'ENDED' where id = ?", postId);

        assertRejected(edit("{\"title\": \"바뀌면 안 됨\"}"), 409, "POST_NOT_EDITABLE");
    }

    @Test
    void 종료_시간이_지났으면_자동_종료_전이라도_POST_NOT_EDITABLE() throws Exception {
        sql("update posts set start_at = ?, end_at = ?, deadline_at = ? where id = ?",
                java.sql.Timestamp.from(Instant.now().minusSeconds(7200)),
                java.sql.Timestamp.from(Instant.now().minusSeconds(60)),
                java.sql.Timestamp.from(Instant.now().minusSeconds(7200)), postId);

        assertRejected(edit("{\"title\": \"바뀌면 안 됨\"}"), 409, "POST_NOT_EDITABLE");
    }

    @Test
    void 모임이_시작했어도_종료_전이면_수정할_수_있다() throws Exception {
        sql("update posts set start_at = ?, end_at = ?, deadline_at = ?, status = 'CLOSED', closed_reason = 'DEADLINE' where id = ?",
                java.sql.Timestamp.from(Instant.now().minusSeconds(600)),
                java.sql.Timestamp.from(Instant.now().plusSeconds(3600)),
                java.sql.Timestamp.from(Instant.now().minusSeconds(600)), postId);

        edit("{\"title\": \"진행 중\"}").andExpect(status().isOk()).andExpect(jsonPath("$.title").value("진행 중"));
    }

    @Test
    void 남이_취소된_글을_고치려_해도_작성자_확인이_먼저라_403이다() throws Exception {
        sql("update posts set status = 'CANCELLED' where id = ?", postId);

        assertRejected(edit("{\"title\": \"x\"}", otherId), 403, "NOT_POST_AUTHOR");
    }

    @Test
    void 요청_형식이_틀리면_400_INVALID_REQUEST() throws Exception {
        assertRejected(edit("{\"capacity\": \"여섯\"}"), 400, "INVALID_REQUEST");
        assertRejected(edit("{\"conditions\": {\"levelMin\": \"GOD\"}}"), 400, "INVALID_REQUEST");
        assertRejected(edit("not json"), 400, "INVALID_REQUEST");
    }

    @Test
    void 작성자가_본문의_authorId로_바꿀_수_없다() throws Exception {
        edit("{\"authorId\": " + otherId + "}").andExpect(status().isOk());

        assertThat(reload().getAuthorId()).isEqualTo(authorId);
    }

    @Test
    void 마감_시간이_지났는데_자동_마감_전인_글의_정원을_확정_인원으로_줄이면_닫힌_사유는_마감이다() throws Exception {
        sql("update posts set confirmed_count = 3, deadline_at = ? where id = ?",
                java.sql.Timestamp.from(Instant.now().minusSeconds(60)), postId);

        edit("{\"capacity\": 3}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.closedReason").value("DEADLINE"));

        assertThat(reload().getClosedReason()).isEqualTo(ClosedReason.DEADLINE);
    }
}
