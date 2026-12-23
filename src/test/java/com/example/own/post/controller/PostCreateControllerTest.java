package com.example.own.post.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.matchesPattern;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.event.EventPayload;
import com.example.own.event.EventPublisher;
import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostStatus;
import com.example.own.post.repository.PostRepository;
import com.example.own.support.UserRows;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** contracts/api/03-posts.md의 POST /v1/posts. DB는 진짜로 저장하고, 이벤트 발행만 가짜로 바꿔 호출을 확인한다. */
@SpringBootTest(properties = "own.s3.bucket=own-test")
@Transactional
class PostCreateControllerTest {

    static final DateTimeFormatter ISO = DateTimeFormatter.ISO_OFFSET_DATE_TIME;
    static final ZoneOffset KST = ZoneOffset.ofHours(9);

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    JwtTokenProvider tokenProvider;

    @Autowired
    PostRepository posts;

    @MockitoBean
    EventPublisher events;

    MockMvc mvc;
    long userId;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        userId = UserRows.insert(jdbc, "셔틀콕");
    }

    private String img(int n) {
        return "https://own-test.s3.ap-northeast-2.amazonaws.com/post/" + userId + "_" + n + ".jpg";
    }

    private static String at(Duration fromNow) {
        return OffsetDateTime.now(KST).plus(fromNow).withNano(0).format(ISO);
    }

    /** 계약의 요청 예시. 바꿀 값만 replace로 바꿔서 쓴다. */
    private String body() {
        return """
                {
                  "title": "주말 배드민턴 초보 모임",
                  "sport": "BADMINTON",
                  "sportOther": null,
                  "region": "12300",
                  "place": "운암동 국민체육센터",
                  "startAt": "%s",
                  "endAt": "%s",
                  "deadlineAt": null,
                  "capacity": 6,
                  "conditions": { "levelMin": "ENTRY", "levelMax": "BEGINNER", "gender": null, "ageMin": null, "ageMax": null },
                  "imageUrls": ["%s"],
                  "description": "라켓 빌려드려요."
                }
                """.formatted(at(Duration.ofDays(2)), at(Duration.ofDays(2).plusHours(2)), img(1));
    }

    private ResultActions create(String json) throws Exception {
        return create(json, userId);
    }

    private ResultActions create(String json, long asUser) throws Exception {
        return mvc.perform(post("/v1/posts")
                .header("Authorization", "Bearer " + tokenProvider.issueAccess(asUser).value())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private void assertRejected(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
        assertThat(posts.count()).isZero();
        verify(events, never()).publish(any());
    }

    @Test
    void 작성하면_201과_계약_형식의_PostDetail을_준다() throws Exception {
        create(body())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.postId").isNumber())
                .andExpect(jsonPath("$.title").value("주말 배드민턴 초보 모임"))
                .andExpect(jsonPath("$.sport").value("BADMINTON"))
                .andExpect(jsonPath("$.sportOther").doesNotExist())
                .andExpect(jsonPath("$.region").value("12300"))
                .andExpect(jsonPath("$.place").value("운암동 국민체육센터"))
                .andExpect(jsonPath("$.startAt", matchesPattern(".*\\+09:00")))
                .andExpect(jsonPath("$.endAt", matchesPattern(".*\\+09:00")))
                .andExpect(jsonPath("$.capacity").value(6))
                .andExpect(jsonPath("$.confirmedCount").value(1))
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.closedReason").doesNotExist())
                .andExpect(jsonPath("$.conditions.levelMin").value("ENTRY"))
                .andExpect(jsonPath("$.conditions.levelMax").value("BEGINNER"))
                .andExpect(jsonPath("$.conditions.gender").doesNotExist())
                .andExpect(jsonPath("$.thumbnailUrl").value(img(1)))
                .andExpect(jsonPath("$.author.userId").value(userId))
                .andExpect(jsonPath("$.author.nickname").value("셔틀콕"))
                .andExpect(jsonPath("$.description").value("라켓 빌려드려요."))
                .andExpect(jsonPath("$.imageUrls", hasSize(1)))
                .andExpect(jsonPath("$.participants", hasSize(1)))
                .andExpect(jsonPath("$.participants[0].userId").value(userId))
                .andExpect(jsonPath("$.participants[0].isAuthor").value(true))
                .andExpect(jsonPath("$.myParticipation").value("AUTHOR"))
                .andExpect(jsonPath("$.joinable.available").value(false))
                .andExpect(jsonPath("$.joinable.reason").value("OWN_POST"))
                .andExpect(jsonPath("$.chatRoomId").doesNotExist())
                .andExpect(jsonPath("$.createdAt", matchesPattern(".*\\+09:00")));
    }

    @Test
    void 마감_시간을_비우면_시작_시간에_마감되고_deadlineCustom은_false() throws Exception {
        String json = body();
        String startAt = json.split("\"startAt\": \"")[1].split("\"")[0];

        create(json)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.deadlineAt").value(startAt))
                .andExpect(jsonPath("$.deadlineCustom").value(false));
    }

    @Test
    void 마감_시간을_정하면_그대로_쓰고_deadlineCustom은_true() throws Exception {
        String deadline = at(Duration.ofDays(1));

        create(body().replace("\"deadlineAt\": null", "\"deadlineAt\": \"" + deadline + "\""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.deadlineAt").value(deadline))
                .andExpect(jsonPath("$.deadlineCustom").value(true));
    }

    @Test
    void 저장된_모집글은_모집_중이고_확정_인원은_작성자_1명이다() throws Exception {
        String response = create(body()).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long postId = Long.parseLong(com.jayway.jsonpath.JsonPath.read(response, "$.postId").toString());

        Post saved = posts.findById(postId).orElseThrow();
        assertThat(saved.getAuthorId()).isEqualTo(userId);
        assertThat(saved.getStatus()).isEqualTo(PostStatus.OPEN);
        assertThat(saved.getConfirmedCount()).isEqualTo(1);
        assertThat(saved.getClosedReason()).isNull();
        assertThat(saved.getImageUrls()).containsExactly(img(1));
    }

    @Test
    void 저장되면_post_created_이벤트를_작성자와_함께_발행한다() throws Exception {
        String response = create(body()).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long postId = Long.parseLong(com.jayway.jsonpath.JsonPath.read(response, "$.postId").toString());

        ArgumentCaptor<EventPayload> payload = ArgumentCaptor.forClass(EventPayload.class);
        verify(events).publish(payload.capture());
        assertThat(payload.getValue()).isEqualTo(new EventPayload.PostCreated(postId, userId));
    }

    @Test
    void 작성자는_요청_본문이_아니라_토큰의_사용자다() throws Exception {
        long other = UserRows.insert(jdbc, "스매시");

        String response = create(body().replace("\"capacity\": 6,", "\"capacity\": 6, \"authorId\": " + other + ","))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.author.userId").value(userId))
                .andReturn().getResponse().getContentAsString();

        long postId = Long.parseLong(com.jayway.jsonpath.JsonPath.read(response, "$.postId").toString());
        assertThat(posts.findById(postId).orElseThrow().getAuthorId()).isEqualTo(userId);
    }

    @Test
    void 조건_없이_사진_없이도_작성할_수_있다() throws Exception {
        String json = body()
                .replaceAll("(?s)\"conditions\": \\{.*?\\},", "")
                .replace("\"imageUrls\": [\"" + img(1) + "\"],", "");

        create(json)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.conditions.levelMin").doesNotExist())
                .andExpect(jsonPath("$.thumbnailUrl").doesNotExist())
                .andExpect(jsonPath("$.imageUrls", hasSize(0)));
    }

    @Test
    void 종목이_기타면_직접_입력한_이름을_저장한다() throws Exception {
        create(body().replace("\"sport\": \"BADMINTON\"", "\"sport\": \"OTHER\"")
                .replace("\"sportOther\": null", "\"sportOther\": \"펜싱\""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sport").value("OTHER"))
                .andExpect(jsonPath("$.sportOther").value("펜싱"));
    }

    @Test
    void 종목이_기타인데_이름이_없거나_짧거나_길면_INVALID_REQUEST() throws Exception {
        String other = body().replace("\"sport\": \"BADMINTON\"", "\"sport\": \"OTHER\"");
        assertRejected(create(other), 400, "INVALID_REQUEST");
        assertRejected(create(other.replace("\"sportOther\": null", "\"sportOther\": \"가\"")), 400, "INVALID_REQUEST");
        assertRejected(create(other.replace("\"sportOther\": null", "\"sportOther\": \"" + "가".repeat(21) + "\"")),
                400, "INVALID_REQUEST");
    }

    @Test
    void 시작_시간이_과거면_INVALID_SCHEDULE_START_IN_PAST() throws Exception {
        String json = body().replaceFirst("\"startAt\": \"[^\"]*\"", "\"startAt\": \"" + at(Duration.ofHours(-1)) + "\"");
        assertRejected(create(json), 400, "INVALID_SCHEDULE");
        create(json).andExpect(jsonPath("$.details[0].reason").value("START_IN_PAST"));
    }

    @Test
    void 시작_시간이_30일_넘으면_INVALID_SCHEDULE_START_TOO_FAR() throws Exception {
        String json = body().replaceFirst("\"startAt\": \"[^\"]*\"", "\"startAt\": \"" + at(Duration.ofDays(31)) + "\"");
        assertRejected(create(json), 400, "INVALID_SCHEDULE");
        create(json).andExpect(jsonPath("$.details[0].reason").value("START_TOO_FAR"));
    }

    @Test
    void 종료_시간이_시작보다_빠르면_INVALID_SCHEDULE_END_BEFORE_START() throws Exception {
        String json = body().replaceFirst("\"endAt\": \"[^\"]*\"", "\"endAt\": \"" + at(Duration.ofDays(1)) + "\"");
        assertRejected(create(json), 400, "INVALID_SCHEDULE");
        create(json).andExpect(jsonPath("$.details[0].reason").value("END_BEFORE_START"));
    }

    @Test
    void 마감_시간이_시작보다_뒤면_INVALID_SCHEDULE_DEADLINE_AFTER_START() throws Exception {
        String json = body().replace("\"deadlineAt\": null", "\"deadlineAt\": \"" + at(Duration.ofDays(3)) + "\"");
        assertRejected(create(json), 400, "INVALID_SCHEDULE");
        create(json).andExpect(jsonPath("$.details[0].reason").value("DEADLINE_AFTER_START"));
    }

    @Test
    void 정원이_2에서_50_밖이면_INVALID_CAPACITY() throws Exception {
        assertRejected(create(body().replace("\"capacity\": 6", "\"capacity\": 1")), 400, "INVALID_CAPACITY");
        assertRejected(create(body().replace("\"capacity\": 6", "\"capacity\": 51")), 400, "INVALID_CAPACITY");
        assertRejected(create(body().replace("\"capacity\": 6", "\"capacity\": 0")), 400, "INVALID_CAPACITY");
    }

    @Test
    void 정원_2와_50은_작성할_수_있다() throws Exception {
        create(body().replace("\"capacity\": 6", "\"capacity\": 2")).andExpect(status().isCreated());
        create(body().replace("\"capacity\": 6", "\"capacity\": 50")).andExpect(status().isCreated());
    }

    @Test
    void 수준_범위가_거꾸로면_INVALID_CONDITION() throws Exception {
        assertRejected(create(body().replace("\"levelMin\": \"ENTRY\", \"levelMax\": \"BEGINNER\"",
                "\"levelMin\": \"ADVANCED\", \"levelMax\": \"BEGINNER\"")), 400, "INVALID_CONDITION");
    }

    @Test
    void 수준_조건의_기준을_고를_수_있고_처음_값은_SELF다() throws Exception {
        create(body()).andExpect(jsonPath("$.conditions.levelBasis").value("SELF"));
        create(body().replace("\"ageMax\": null", "\"ageMax\": null, \"levelBasis\": \"OWN_LEVEL\""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.conditions.levelBasis").value("OWN_LEVEL"));
    }

    @Test
    void 기타_종목에는_OWN_등급_기준을_쓸_수_없다() throws Exception {
        assertRejected(create(body()
                .replace("\"sport\": \"BADMINTON\"", "\"sport\": \"OTHER\"")
                .replace("\"sportOther\": null", "\"sportOther\": \"스쿼시\"")
                .replace("\"ageMax\": null", "\"ageMax\": null, \"levelBasis\": \"OWN_LEVEL\"")),
                400, "INVALID_CONDITION");
    }

    @Test
    void 나이_범위가_거꾸로면_INVALID_CONDITION() throws Exception {
        assertRejected(create(body().replace("\"ageMin\": null, \"ageMax\": null",
                "\"ageMin\": 30, \"ageMax\": 20")), 400, "INVALID_CONDITION");
    }

    @Test
    void 나이는_한쪽만_보내도_된다() throws Exception {
        create(body().replace("\"ageMin\": null, \"ageMax\": null", "\"ageMin\": 20, \"ageMax\": null"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.conditions.ageMin").value(20))
                .andExpect(jsonPath("$.conditions.ageMax").doesNotExist());
    }

    @Test
    void 사진이_4장이면_TOO_MANY_IMAGES() throws Exception {
        assertRejected(create(body().replaceFirst("\"imageUrls\": \\[[^\\]]*\\]",
                "\"imageUrls\": [\"" + img(1) + "\",\"" + img(2) + "\",\"" + img(3) + "\",\"" + img(4) + "\"]")),
                400, "TOO_MANY_IMAGES");
    }

    @Test
    void 외부_주소나_다른_사람의_사진_주소는_INVALID_REQUEST() throws Exception {
        assertRejected(create(body().replaceFirst("\"imageUrls\": \\[[^\\]]*\\]",
                "\"imageUrls\": [\"https://tracker.example/p.gif\"]")), 400, "INVALID_REQUEST");
        String others = "https://own-test.s3.ap-northeast-2.amazonaws.com/post/" + (userId + 1) + "_1.jpg";
        assertRejected(create(body().replaceFirst("\"imageUrls\": \\[[^\\]]*\\]",
                "\"imageUrls\": [\"" + others + "\"]")), 400, "INVALID_REQUEST");
    }

    @Test
    void 빈_문자열_사진이_많아도_오류_detail은_늘어나지_않는다() throws Exception {
        String blanks = String.join(",", java.util.Collections.nCopies(5000, "\"\""));
        create(body().replaceFirst("\"imageUrls\": \\[[^\\]]*\\]", "\"imageUrls\": [" + blanks + "]"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TOO_MANY_IMAGES"))
                .andExpect(jsonPath("$.details", hasSize(0)));
    }

    @Test
    void 사진_3장은_작성할_수_있고_첫_사진이_썸네일이다() throws Exception {
        create(body().replaceFirst("\"imageUrls\": \\[[^\\]]*\\]",
                "\"imageUrls\": [\"" + img(1) + "\",\"" + img(2) + "\",\"" + img(3) + "\"]"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.imageUrls", hasSize(3)))
                .andExpect(jsonPath("$.thumbnailUrl").value(img(1)));
    }

    @Test
    void 제목이_40자를_넘거나_비었으면_INVALID_REQUEST() throws Exception {
        assertRejected(create(body().replace("주말 배드민턴 초보 모임", "가".repeat(41))), 400, "INVALID_REQUEST");
        assertRejected(create(body().replace("\"title\": \"주말 배드민턴 초보 모임\"", "\"title\": \" \"")),
                400, "INVALID_REQUEST");
    }

    @Test
    void 제목_40자는_작성할_수_있다() throws Exception {
        create(body().replace("주말 배드민턴 초보 모임", "가".repeat(40))).andExpect(status().isCreated());
    }

    @Test
    void 설명이_1000자를_넘으면_INVALID_REQUEST() throws Exception {
        assertRejected(create(body().replace("라켓 빌려드려요.", "가".repeat(1001))), 400, "INVALID_REQUEST");
    }

    @Test
    void 설명_1000자는_작성할_수_있다() throws Exception {
        create(body().replace("라켓 빌려드려요.", "가".repeat(1000))).andExpect(status().isCreated());
    }

    @Test
    void 광주_밖_전국_시군구에도_작성할_수_있다() throws Exception {
        create(body().replace("\"region\": \"12300\"", "\"region\": \"11680\""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.region").value("11680"));
    }

    @Test
    void 필수값이_빠졌거나_형식이_틀리면_INVALID_REQUEST() throws Exception {
        assertRejected(create(body().replace("\"sport\": \"BADMINTON\",", "")), 400, "INVALID_REQUEST");
        assertRejected(create(body().replace("\"region\": \"12300\"", "\"region\": \"SEOUL\"")), 400, "INVALID_REQUEST");
        assertRejected(create(body().replace("\"region\": \"12300\"", "\"region\": \"BUK_GU\"")), 400, "INVALID_REQUEST");
        assertRejected(create(body().replace("\"region\": \"12300\"", "\"region\": \"99999\"")), 400, "INVALID_REQUEST");
        assertRejected(create(body().replace("\"capacity\": 6,", "")), 400, "INVALID_REQUEST");
        assertRejected(create(body().replaceFirst("\"startAt\": \"[^\"]*\"", "\"startAt\": \"내일\"")), 400, "INVALID_REQUEST");
        assertRejected(create("{}"), 400, "INVALID_REQUEST");
    }

    @Test
    void 토큰이_없으면_401이고_저장하지_않는다() throws Exception {
        mvc.perform(post("/v1/posts").contentType(MediaType.APPLICATION_JSON).content(body()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        assertThat(posts.count()).isZero();
        verify(events, never()).publish(any());
    }

    @Test
    void 존재하지_않는_사용자의_토큰이면_USER_NOT_FOUND() throws Exception {
        assertRejected(create(body(), userId + 9999), 404, "USER_NOT_FOUND");
    }

    @Test
    void 시작_시간은_UTC로_저장되고_응답은_한국_시간이다() throws Exception {
        String startAt = OffsetDateTime.now(ZoneOffset.UTC).plusDays(2).withNano(0).format(ISO);
        String json = body().replaceFirst("\"startAt\": \"[^\"]*\"", "\"startAt\": \"" + startAt + "\"")
                .replaceFirst("\"endAt\": \"[^\"]*\"",
                        "\"endAt\": \"" + OffsetDateTime.parse(startAt).plusHours(2).format(ISO) + "\"");

        String response = create(json).andExpect(status().isCreated())
                .andExpect(jsonPath("$.startAt", matchesPattern(".*\\+09:00")))
                .andReturn().getResponse().getContentAsString();

        String returned = com.jayway.jsonpath.JsonPath.read(response, "$.startAt");
        assertThat(Instant.from(ISO.parse(returned))).isEqualTo(Instant.from(ISO.parse(startAt)));
    }
}
