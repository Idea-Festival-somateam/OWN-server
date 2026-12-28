package com.example.own.attendance.controller;

import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.attendance.domain.AttendanceStatus;
import com.example.own.club.domain.ClubJoinType;
import com.example.own.club.domain.ClubRole;
import com.example.own.event.EventPublisher;
import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.support.ClubRows;
import com.example.own.support.GwangjuRegions;
import com.example.own.support.UserRows;
import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** 출석률 계산, 프로필·참가자 목록, 참가 조건 (PRD v2 BR-65~69, contracts/api/00-common.md의 '경기 기록'). */
@SpringBootTest
@Transactional
class AttendanceRateControllerTest {

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    JwtTokenProvider tokenProvider;

    @Autowired
    EntityManager em;

    @MockitoBean
    EventPublisher events;

    MockMvc mvc;
    long host;
    long user;
    long clubId;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        host = UserRows.insert(jdbc, "클럽장");
        user = UserRows.insert(jdbc, "신청자");
        clubId = ClubRows.insert(jdbc, "북구셔틀콕", host, 20, ClubJoinType.INSTANT);
        ClubRows.addMember(jdbc, clubId, user, ClubRole.MEMBER);
    }

    // --- 계산과 프로필 ---

    @Test
    void 기록이_없으면_0번이고_나머지는_null이다() throws Exception {
        profile(user).andExpect(status().isOk())
                .andExpect(jsonPath("$.attendance.recordCount").value(0))
                .andExpect(jsonPath("$.attendance.attendedCount").value(nullValue()))
                .andExpect(jsonPath("$.attendance.lateCount").value(nullValue()))
                .andExpect(jsonPath("$.attendance.rate").value(nullValue()));
    }

    @Test
    void 기록_4번이면_모으는_중이고_5번이면_보인다() throws Exception {
        records(user, 1, 3, AttendanceStatus.PRESENT);
        records(user, 4, 4, AttendanceStatus.NO_SHOW);
        profile(user).andExpect(jsonPath("$.attendance.recordCount").value(4))
                .andExpect(jsonPath("$.attendance.rate").value(nullValue()));

        records(user, 5, 5, AttendanceStatus.LATE);
        profile(user).andExpect(jsonPath("$.attendance.recordCount").value(5))
                .andExpect(jsonPath("$.attendance.attendedCount").value(4))
                .andExpect(jsonPath("$.attendance.lateCount").value(1))
                .andExpect(jsonPath("$.attendance.rate").value(80));
    }

    @Test
    void 연락_후_불참은_횟수에도_비율에도_들어가지_않는다() throws Exception {
        records(user, 1, 4, AttendanceStatus.PRESENT);
        records(user, 5, 9, AttendanceStatus.EXCUSED);

        profile(user).andExpect(jsonPath("$.attendance.recordCount").value(4))
                .andExpect(jsonPath("$.attendance.rate").value(nullValue()));
    }

    @Test
    void 최근_20번만_세서_21번째로_오래된_노쇼는_빠진다() throws Exception {
        records(user, 1, 19, AttendanceStatus.PRESENT);
        records(user, 20, 20, AttendanceStatus.NO_SHOW);
        profile(user).andExpect(jsonPath("$.attendance.recordCount").value(20))
                .andExpect(jsonPath("$.attendance.attendedCount").value(19))
                .andExpect(jsonPath("$.attendance.rate").value(95));

        // 가장 최근 모임이 하나 더 생기면 가장 오래된 노쇼가 밀려난다
        records(user, 0, 0, AttendanceStatus.LATE);
        profile(user).andExpect(jsonPath("$.attendance.recordCount").value(20))
                .andExpect(jsonPath("$.attendance.attendedCount").value(20))
                .andExpect(jsonPath("$.attendance.lateCount").value(1))
                .andExpect(jsonPath("$.attendance.rate").value(100));
    }

    @Test
    void 연락_후_불참은_최근_20번의_자리도_차지하지_않는다() throws Exception {
        records(user, 1, 10, AttendanceStatus.EXCUSED);
        records(user, 11, 29, AttendanceStatus.PRESENT);
        records(user, 30, 31, AttendanceStatus.NO_SHOW);

        profile(user).andExpect(jsonPath("$.attendance.recordCount").value(20))
                .andExpect(jsonPath("$.attendance.attendedCount").value(19));
    }

    @Test
    void 다른_사람의_기록은_섞이지_않고_내_정보와_공개_프로필이_같다() throws Exception {
        records(user, 1, 5, AttendanceStatus.PRESENT);
        records(host, 1, 5, AttendanceStatus.NO_SHOW);
        // 모두 비공개로 해도 출석률은 보인다 (BR-67)
        sql("update users set gender_public = false, age_public = false, region_public = false where id = ?", user);

        profile(user).andExpect(jsonPath("$.regions").value(nullValue()))
                .andExpect(jsonPath("$.attendance.rate").value(100));
        mvc.perform(as(get("/v1/me"), user)).andExpect(status().isOk())
                .andExpect(jsonPath("$.attendance.recordCount").value(5))
                .andExpect(jsonPath("$.attendance.attendedCount").value(5))
                .andExpect(jsonPath("$.attendance.lateCount").value(0))
                .andExpect(jsonPath("$.attendance.rate").value(100));
        profile(host).andExpect(jsonPath("$.attendance.rate").value(0));
    }

    @Test
    void 출석을_저장하거나_고치면_바로_바뀐다() throws Exception {
        records(user, 10, 13, AttendanceStatus.PRESENT);
        long postId = createPost(null, true);
        join(postId, user).andExpect(status().isCreated());
        sql("update posts set start_at = ?, deadline_at = ?, end_at = ? where id = ?", ago(3), ago(3), ago(1), postId);

        saveAttendance(postId, "NO_SHOW");
        profile(user).andExpect(jsonPath("$.attendance.recordCount").value(5))
                .andExpect(jsonPath("$.attendance.rate").value(80));
        saveAttendance(postId, "LATE");
        profile(user).andExpect(jsonPath("$.attendance.lateCount").value(1))
                .andExpect(jsonPath("$.attendance.rate").value(100));
        saveAttendance(postId, "EXCUSED");
        profile(user).andExpect(jsonPath("$.attendance.recordCount").value(4))
                .andExpect(jsonPath("$.attendance.rate").value(nullValue()));
    }

    // --- 참가자 목록 ---

    @Test
    void 참가자_목록의_출석률은_모집글_작성자에게만_보인다() throws Exception {
        records(user, 1, 5, AttendanceStatus.PRESENT);
        // 클럽 모집글이고 작성자는 클럽장이 아니다
        long author = UserRows.insert(jdbc, "운영진");
        ClubRows.addMember(jdbc, clubId, author, ClubRole.STAFF);
        long postId = createPost(author, null, true);
        join(postId, user).andExpect(status().isCreated());

        String path = "/v1/posts/" + postId + "/participants";
        mvc.perform(as(get(path), author)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].userId").value(author))
                .andExpect(jsonPath("$[0].attendance.recordCount").value(0))
                .andExpect(jsonPath("$[0].attendance.rate").value(nullValue()))
                .andExpect(jsonPath("$[1].userId").value(user))
                .andExpect(jsonPath("$[1].attendance.recordCount").value(5))
                .andExpect(jsonPath("$[1].attendance.rate").value(100));
        for (ResultActions other : new ResultActions[] {
                mvc.perform(get(path)), mvc.perform(as(get(path), user)), mvc.perform(as(get(path), host))}) {
            other.andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(2))
                    .andExpect(jsonPath("$[*].attendance").value(everyItem(nullValue())));
        }
    }

    // --- 참가 조건 ---

    @Test
    void 출석률이_모자라면_신청할_수_없고_같으면_된다() throws Exception {
        records(user, 1, 7, AttendanceStatus.PRESENT);
        records(user, 8, 11, AttendanceStatus.NO_SHOW); // 7/11 = 63%
        for (boolean club : new boolean[] {true, false}) {
            long postId = createPost(70, club);
            join(postId, user).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("CONDITION_NOT_MET"))
                    .andExpect(jsonPath("$.details[0].field").value("attendanceRate"))
                    .andExpect(jsonPath("$.details[0].reason").value("OUT_OF_RANGE"));
            mvc.perform(as(get("/v1/posts/" + postId), user))
                    .andExpect(jsonPath("$.conditions.attendanceRateMin").value(70))
                    .andExpect(jsonPath("$.joinable.available").value(false))
                    .andExpect(jsonPath("$.joinable.reason").value("CONDITION_NOT_MET"));
            join(createPost(50, club), user).andExpect(status().isCreated());
        }

        sql("delete from attendances where id = (select max(id) from attendances where user_id = ?)", user); // 7/10 = 70%
        join(createPost(70, false), user).andExpect(status().isCreated());
    }

    @Test
    void 기록이_5번_미만이면_모두_노쇼여도_조건을_통과한다() throws Exception {
        records(user, 1, 4, AttendanceStatus.NO_SHOW);
        join(createPost(90, false), user).andExpect(status().isCreated());

        records(user, 5, 5, AttendanceStatus.NO_SHOW);
        join(createPost(90, false), user).andExpect(status().isForbidden());
    }

    @Test
    void 조건을_고치면_새로_신청하는_사람부터_적용하고_정한_값만_받는다() throws Exception {
        records(user, 1, 5, AttendanceStatus.NO_SHOW);
        long postId = createPost(null, false);
        mvc.perform(get("/v1/posts/" + postId)).andExpect(jsonPath("$.conditions.attendanceRateMin").value(nullValue()));

        edit(postId, "{\"conditions\": {\"attendanceRateMin\": 60}}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_CONDITION"));
        edit(postId, "{\"conditions\": {\"attendanceRateMin\": 50}}").andExpect(status().isOk())
                .andExpect(jsonPath("$.conditions.attendanceRateMin").value(50));
        join(postId, user).andExpect(status().isForbidden());
        edit(postId, "{\"conditions\": {}}").andExpect(status().isOk())
                .andExpect(jsonPath("$.conditions.attendanceRateMin").value(nullValue()));
        join(postId, user).andExpect(status().isCreated());

        send(post("/v1/posts"), host, body(", \"conditions\": {\"attendanceRateMin\": 80}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_CONDITION"));
    }

    @Test
    void 조건_추천에는_출석률이_모자란_글이_나오지_않는다() throws Exception {
        records(user, 1, 5, AttendanceStatus.NO_SHOW);
        sql("insert into user_regions (user_id, region, display_order) values (?, ?, 0)", user, GwangjuRegions.BUK_GU.code());
        sql("insert into user_sports (user_id, sport, sport_level, display_order) values (?, 'BADMINTON', 'BEGINNER', 0)", user);
        createPost(50, false);
        long open = createPost(null, false);

        mvc.perform(as(get("/v1/recommendations"), user)).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].post.postId").value(open));
    }

    // --- 도우미 ---

    /** 며칠 전부터 며칠 전까지 하루에 하나씩, 끝난 모임과 그 사람의 출석을 넣는다. */
    private void records(long userId, int fromDaysAgo, int toDaysAgo, AttendanceStatus status) {
        for (int days = fromDaysAgo; days <= toDaysAgo; days++) {
            long postId = pastPost(ago(days * 24 + 3));
            sql("insert into attendances (post_id, user_id, status) values (?, ?, ?)", postId, userId, status.name());
        }
    }

    private long pastPost(OffsetDateTime endAt) {
        sql("""
                insert into posts (author_id, club_id, join_scope, title, sport, region, place, start_at, start_hour, end_at,
                    deadline_at, deadline_custom, capacity, confirmed_count, status, description, created_at)
                values (?, ?, 'ANYONE', '지난 모임', 'BADMINTON', '12300', '체육관', ?, 14, ?, ?, false, 6, 1, 'ENDED', '설명', ?)
                """, host, clubId, endAt.minusHours(2), endAt, endAt.minusHours(2), endAt.minusDays(1));
        return jdbc.queryForObject("select max(id) from posts", Long.class);
    }

    private void saveAttendance(long postId, String status) throws Exception {
        // 출석을 고치려면 방장이 QR을 띄웠던 모임이어야 한다
        em.flush();
        if (jdbc.queryForObject("select count(*) from attendance_sheets where post_id = ?", Integer.class, postId) == 0) {
            sql("insert into attendance_sheets (post_id, auto_recorded, qr_token, qr_opened_at)"
                    + " values (?, false, 't', current_timestamp)", postId);
        }
        send(put("/v1/posts/" + postId + "/attendance"), host, """
                {"records": [{"userId": %d, "status": "PRESENT"}, {"userId": %d, "status": "%s"}]}
                """.formatted(host, user, status)).andExpect(status().isOk());
    }

    private ResultActions profile(long userId) throws Exception {
        return mvc.perform(get("/v1/users/" + userId));
    }

    private ResultActions join(long postId, long userId) throws Exception {
        return mvc.perform(as(post("/v1/posts/" + postId + "/participations"), userId));
    }

    private ResultActions edit(long postId, String body) throws Exception {
        return send(patch("/v1/posts/" + postId), host, body);
    }

    private long createPost(Integer attendanceRateMin, boolean club) throws Exception {
        return createPost(host, attendanceRateMin, club);
    }

    private long createPost(long author, Integer attendanceRateMin, boolean club) throws Exception {
        String extra = ", \"conditions\": {\"attendanceRateMin\": " + attendanceRateMin + "}"
                + (club ? ", \"clubId\": " + clubId + ", \"joinScope\": \"ANYONE\"" : "");
        String created = send(post("/v1/posts"), author, body(extra))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(created, "$.postId")).longValue();
    }

    private static String body(String extra) {
        OffsetDateTime start = OffsetDateTime.now().plusDays(3).truncatedTo(ChronoUnit.SECONDS);
        return """
                {"title": "정기 모임", "sport": "BADMINTON", "region": "%s", "place": "체육관", "startAt": "%s",
                 "endAt": "%s", "capacity": 6, "description": "같이 해요"%s}
                """.formatted(GwangjuRegions.BUK_GU.code(), start, start.plusHours(2), extra);
    }

    private ResultActions send(MockHttpServletRequestBuilder request, long userId, String body) throws Exception {
        return mvc.perform(as(request, userId).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, long userId) {
        return request.header("Authorization", "Bearer " + tokenProvider.issueAccess(userId).value());
    }

    /** 시간대까지 넣어야 H2가 서버의 시간대로 잘못 읽지 않는다. */
    private static OffsetDateTime ago(int hours) {
        return Instant.now().minus(Duration.ofHours(hours)).atOffset(ZoneOffset.UTC);
    }

    private void sql(String sql, Object... args) {
        em.flush();
        jdbc.update(sql, args);
        em.clear();
    }
}
