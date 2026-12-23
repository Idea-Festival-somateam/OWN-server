package com.example.own.club.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.club.repository.ClubRepository;
import com.example.own.event.EventPayload;
import com.example.own.event.EventPublisher;
import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.support.UserRows;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** contracts/api/09-club.md의 POST /v1/clubs. DB는 진짜로 저장하고, 이벤트 발행만 가짜로 바꿔 호출을 확인한다. */
@SpringBootTest(properties = "own.s3.bucket=own-test")
@Transactional
class ClubCreateControllerTest {

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    JwtTokenProvider tokenProvider;

    @MockitoSpyBean
    ClubRepository clubs;

    @MockitoBean
    EventPublisher events;

    MockMvc mvc;
    long userId;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        userId = UserRows.insert(jdbc, "셔틀콕");
    }

    /** 계약의 요청 예시. 바꿀 값만 replace로 바꿔서 쓴다. */
    private static String body() {
        return """
                {
                  "name": "북구 셔틀콕",
                  "sport": "BADMINTON",
                  "sportOther": null,
                  "region": "12300",
                  "description": "주말마다 칩니다.",
                  "imageUrl": null,
                  "capacity": 30,
                  "joinType": "APPROVAL"
                }
                """;
    }

    private static String named(String name) {
        return body().replace("북구 셔틀콕", name);
    }

    private static String imageOf(String directory, long ownerId) {
        return "https://own-test.s3.ap-northeast-2.amazonaws.com/" + directory + "/" + ownerId + "_1734400000_a.jpg";
    }

    private static String withImage(String url) {
        return body().replace("\"imageUrl\": null", "\"imageUrl\": \"" + url + "\"");
    }

    private ResultActions create(String json) throws Exception {
        return create(json, userId);
    }

    private ResultActions create(String json, long asUser) throws Exception {
        return mvc.perform(post("/v1/clubs")
                .header("Authorization", "Bearer " + tokenProvider.issueAccess(asUser).value())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private void assertRejected(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
        assertThat(clubs.count()).isZero();
        verify(events, never()).publish(any());
    }

    @Test
    void 만들면_201과_계약_형식의_ClubDetail을_준다() throws Exception {
        create(body())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.length()").value(15))
                .andExpect(jsonPath("$.clubId").isNumber())
                .andExpect(jsonPath("$.name").value("북구 셔틀콕"))
                .andExpect(jsonPath("$.sport").value("BADMINTON"))
                .andExpect(jsonPath("$.sportOther").value(nullValue()))
                .andExpect(jsonPath("$.region").value("12300"))
                .andExpect(jsonPath("$.imageUrl").value(nullValue()))
                .andExpect(jsonPath("$.memberCount").value(1))
                .andExpect(jsonPath("$.capacity").value(30))
                .andExpect(jsonPath("$.joinType").value("APPROVAL"))
                .andExpect(jsonPath("$.description").value("주말마다 칩니다."))
                .andExpect(jsonPath("$.leader.userId").value(userId))
                .andExpect(jsonPath("$.leader.nickname").value("셔틀콕"))
                .andExpect(jsonPath("$.leader.profileImageUrl").value(nullValue()))
                .andExpect(jsonPath("$.myRole").value("LEADER"))
                .andExpect(jsonPath("$.myJoinRequest").value(nullValue()))
                .andExpect(jsonPath("$.joinable").value(nullValue()))
                .andExpect(jsonPath("$.createdAt", matchesPattern(".*\\+09:00")));
    }

    @Test
    void 만든_사람이_클럽장으로_저장되고_club_created_이벤트가_나간다() throws Exception {
        String json = create(body()).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long clubId = ((Number) JsonPath.read(json, "$.clubId")).longValue();

        assertThat(jdbc.queryForList("select user_id, role from club_members where club_id = ?", clubId))
                .singleElement()
                .satisfies(row -> {
                    assertThat(((Number) row.get("user_id")).longValue()).isEqualTo(userId);
                    assertThat(row.get("role")).hasToString("LEADER");
                });
        verify(events).publish(new EventPayload.ClubCreated(clubId, userId));
    }

    @Test
    void 한_사람이_여러_클럽을_만들_수_있다() throws Exception {
        create(named("첫 클럽")).andExpect(status().isCreated());
        create(named("둘째 클럽")).andExpect(status().isCreated());

        assertThat(clubs.count()).isEqualTo(2);
    }

    @Test
    void 이름의_앞뒤_띄어쓰기는_지우고_저장한다() throws Exception {
        create(named("  북구  셔틀콕 ")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("북구  셔틀콕"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Own Club", "own club", "OWNCLUB", " o w n C l u b "})
    void 대소문자나_띄어쓰기만_다른_이름이_있으면_409_CLUB_NAME_DUPLICATED(String name) throws Exception {
        create(named("Own Club")).andExpect(status().isCreated());

        create(named(name), UserRows.insert(jdbc, "스매시"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CLUB_NAME_DUPLICATED"));
        assertThat(clubs.count()).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "북", "  북  ", "북구!", "가나다라마바사아자차카타파하가나다라마바사"})
    void 이름_규칙에_어긋나면_400_INVALID_REQUEST(String name) throws Exception {
        assertRejected(create(named(name)).andExpect(jsonPath("$.details[0].field").value("name")),
                400, "INVALID_REQUEST");
    }

    @ParameterizedTest
    @ValueSource(ints = {2, 100})
    void 정원은_2명부터_100명까지_된다(int capacity) throws Exception {
        create(body().replace("\"capacity\": 30", "\"capacity\": " + capacity)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.capacity").value(capacity));
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 0, 1, 101})
    void 정원이_2명부터_100명을_벗어나면_400_INVALID_CLUB_CAPACITY(int capacity) throws Exception {
        assertRejected(create(body().replace("\"capacity\": 30", "\"capacity\": " + capacity)), 400, "INVALID_CLUB_CAPACITY");
    }

    @Test
    void 기타_종목은_종목_이름을_같이_저장한다() throws Exception {
        create(body().replace("BADMINTON", "OTHER").replace("\"sportOther\": null", "\"sportOther\": \" 스쿼시 \""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sport").value("OTHER"))
                .andExpect(jsonPath("$.sportOther").value("스쿼시"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "\"\"", "\"검\"", "\"가나다라마바사아자차카타파하가나다라마바사\""})
    void 기타_종목인데_종목_이름이_없거나_2자부터_20자가_아니면_400(String sportOther) throws Exception {
        assertRejected(create(body().replace("BADMINTON", "OTHER")
                .replace("\"sportOther\": null", "\"sportOther\": " + sportOther)), 400, "INVALID_REQUEST");
    }

    @ParameterizedTest
    @CsvSource({"name, 북구 셔틀콕", "sport, BADMINTON", "region, 12300", "joinType, APPROVAL"})
    void 필수_값이_없으면_400_INVALID_REQUEST(String field, String value) throws Exception {
        assertRejected(create(body().replace("\"" + value + "\"", "null"))
                .andExpect(jsonPath("$.details[0].field").value(field)), 400, "INVALID_REQUEST");
    }

    @Test
    void 정원이_없으면_400_INVALID_REQUEST() throws Exception {
        assertRejected(create(body().replace("\"capacity\": 30", "\"capacity\": null")), 400, "INVALID_REQUEST");
    }

    @ParameterizedTest
    @CsvSource({"BADMINTON, CHESS", "12300, SEOUL", "12300, BUK_GU", "12300, 99999", "APPROVAL, INVITE"})
    void 목록에_없는_종목_지역_가입_방식이면_400_INVALID_REQUEST(String valid, String unknown) throws Exception {
        assertRejected(create(body().replace(valid, unknown)), 400, "INVALID_REQUEST");
    }

    @Test
    void 소개는_150자까지_되고_비우면_null이다() throws Exception {
        create(body().replace("주말마다 칩니다.", "가".repeat(150))).andExpect(status().isCreated());
        create(named("소개 없는 클럽").replace("주말마다 칩니다.", "")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.description").value(nullValue()));
    }

    @Test
    void 소개가_150자를_넘으면_400_INVALID_REQUEST() throws Exception {
        assertRejected(create(body().replace("주말마다 칩니다.", "가".repeat(151))), 400, "INVALID_REQUEST");
    }

    @Test
    void 본인이_올린_클럽_사진을_넣을_수_있다() throws Exception {
        create(withImage(imageOf("club", userId))).andExpect(status().isCreated())
                .andExpect(jsonPath("$.imageUrl").value(imageOf("club", userId)));
    }

    @Test
    void 남이_올린_사진이나_다른_곳의_주소면_400_INVALID_REQUEST() throws Exception {
        assertRejected(create(withImage(imageOf("club", userId + 1))), 400, "INVALID_REQUEST");
        assertRejected(create(withImage(imageOf("post", userId))), 400, "INVALID_REQUEST");
        assertRejected(create(withImage("https://example.com/club/" + userId + "_1.jpg")), 400, "INVALID_REQUEST");
        assertRejected(create(withImage(imageOf("club", userId) + "a".repeat(500))), 400, "INVALID_REQUEST");
        String mine = "https://own-test.s3.ap-northeast-2.amazonaws.com/club/" + userId + "_";
        assertRejected(create(withImage(mine)), 400, "INVALID_REQUEST");
        assertRejected(create(withImage(mine + "/../" + (userId + 1) + "_1734400000_a.jpg")), 400, "INVALID_REQUEST");
    }

    @Test
    void 확인한_뒤에_같은_이름이_먼저_저장돼도_409_CLUB_NAME_DUPLICATED() throws Exception {
        create(named("Own Club")).andExpect(status().isCreated());
        // 동시에 만들어서 중복 확인을 둘 다 통과한 상황. DB 유니크 제약이 막는다
        doReturn(false).when(clubs).existsByNameKey("ownclub");

        create(named("Own Club")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CLUB_NAME_DUPLICATED"));
    }

    @Test
    void 로그인하지_않으면_401_UNAUTHORIZED() throws Exception {
        assertRejected(mvc.perform(post("/v1/clubs").contentType(MediaType.APPLICATION_JSON).content(body())),
                401, "UNAUTHORIZED");
    }

    @Test
    void 토큰의_회원이_DB에_없으면_404_USER_NOT_FOUND() throws Exception {
        assertRejected(create(body(), userId + 1000), 404, "USER_NOT_FOUND");
    }
}
