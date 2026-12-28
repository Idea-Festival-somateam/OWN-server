package com.example.own.attendance.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.event.EventPublisher;
import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.support.GwangjuRegions;
import com.example.own.support.UserRows;
import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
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

/** QR 출석: 방장이 만들고 참가자가 찍는다. 방장이 안 오면 참가자 절반 이상의 신고로 노쇼가 된다. */
@SpringBootTest
@Transactional
class AttendanceQrControllerTest {

    static final double LAT = 35.1740;
    static final double LNG = 126.9120;
    /** 위도 0.001도는 약 111m */
    static final double NEAR = LAT + 0.002;
    static final double FAR = LAT + 0.004;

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
    long first;
    long second;
    long third;
    long outsider;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        host = UserRows.insert(jdbc, "방장");
        first = UserRows.insert(jdbc, "참가일");
        second = UserRows.insert(jdbc, "참가이");
        third = UserRows.insert(jdbc, "참가삼");
        outsider = UserRows.insert(jdbc, "외부인");
    }

    @Test
    void 방장은_300m_안에서만_QR을_만들고_참가자가_찍으면_출석이_된다() throws Exception {
        long postId = meeting(first, second);
        startsIn(postId, Duration.ofMinutes(10));

        rejected(open(postId, host, FAR), 409, "QR_TOO_FAR");
        rejected(open(postId, first, LAT), 403, "FORBIDDEN");
        String token = token(open(postId, host, NEAR).andExpect(status().isOk()));
        assertThat(token(open(postId, host, LAT))).isEqualTo(token);

        rejected(checkIn(postId, first, "wrong"), 400, "INVALID_QR");
        rejected(checkIn(postId, outsider, token), 403, "FORBIDDEN");
        rejected(checkIn(postId, host, token), 403, "FORBIDDEN");
        checkIn(postId, first, token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.qr.myStatus").value("PRESENT"))
                .andExpect(jsonPath("$.qr.canCheckIn").value(false));
        checkIn(postId, first, token).andExpect(status().isOk());

        assertThat(statuses(postId)).containsExactly("PRESENT", "PRESENT");
        view(postId, second)
                .andExpect(jsonPath("$.qr.opened").value(true))
                .andExpect(jsonPath("$.qr.canCheckIn").value(true))
                .andExpect(jsonPath("$.qr.hasLocation").value(true));
    }

    @Test
    void 시작_30분_전보다_이르거나_끝난_뒤에는_QR을_만들_수_없다() throws Exception {
        long postId = meeting(first);

        startsIn(postId, Duration.ofMinutes(31));
        rejected(open(postId, host, LAT), 409, "QR_NOT_AVAILABLE");
        startsIn(postId, Duration.ofHours(-3));
        rejected(open(postId, host, LAT), 409, "QR_NOT_AVAILABLE");
    }

    @Test
    void 참가자_절반_이상이_누르면_방장이_노쇼가_되고_누른_사람은_출석이_된다() throws Exception {
        long postId = meeting(first, second, third);

        startsIn(postId, Duration.ofMinutes(-14));
        rejected(report(postId, first), 409, "HOST_ABSENT_NOT_AVAILABLE");

        startsIn(postId, Duration.ofMinutes(-15));
        rejected(report(postId, host), 403, "FORBIDDEN");
        rejected(report(postId, outsider), 403, "FORBIDDEN");
        report(postId, first)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.qr.hostAbsent").value(false))
                .andExpect(jsonPath("$.qr.reportCount").value(1))
                .andExpect(jsonPath("$.qr.reportsNeeded").value(2));
        // 두 번 눌러도 한 번이다
        report(postId, first).andExpect(jsonPath("$.qr.reportCount").value(1));
        assertThat(statuses(postId)).isEmpty();

        report(postId, second).andExpect(jsonPath("$.qr.hostAbsent").value(true));
        assertThat(statuses(postId)).containsExactly("NO_SHOW", "PRESENT", "PRESENT");
        rejected(open(postId, host, LAT), 409, "HOST_ABSENT_CONFIRMED");

        report(postId, third).andExpect(status().isOk());
        assertThat(statuses(postId)).containsExactly("NO_SHOW", "PRESENT", "PRESENT", "PRESENT");
    }

    @Test
    void 방장이_QR을_만들면_안_왔다고_누를_수_없다() throws Exception {
        long postId = meeting(first);
        startsIn(postId, Duration.ofMinutes(-20));
        open(postId, host, LAT).andExpect(status().isOk());

        rejected(report(postId, first), 409, "HOST_ABSENT_NOT_AVAILABLE");
        view(postId, first).andExpect(jsonPath("$.qr.canReportHostAbsent").value(false));
    }

    private long meeting(long... participants) throws Exception {
        OffsetDateTime start = OffsetDateTime.now().plusDays(3).truncatedTo(ChronoUnit.SECONDS);
        String body = send(post("/v1/posts"), host, """
                {"title": "정기 모임", "sport": "BADMINTON", "region": "%s", "place": "체육관", "startAt": "%s",
                 "endAt": "%s", "capacity": 6, "description": "같이 해요", "latitude": %s, "longitude": %s}
                """.formatted(GwangjuRegions.BUK_GU.code(), start, start.plusHours(2), LAT, LNG))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long postId = ((Number) JsonPath.read(body, "$.postId")).longValue();
        for (long participant : participants) {
            mvc.perform(as(post("/v1/posts/" + postId + "/participations"), participant))
                    .andExpect(status().isCreated());
        }
        return postId;
    }

    /** 모임이 지금부터 그만큼 뒤에 시작하는 2시간짜리가 되게 한다. */
    private void startsIn(long postId, Duration after) {
        em.flush();
        Instant start = Instant.now().plus(after);
        jdbc.update("update posts set start_at = ?, deadline_at = ?, end_at = ? where id = ?",
                start.atOffset(ZoneOffset.UTC), start.atOffset(ZoneOffset.UTC),
                start.plus(Duration.ofHours(2)).atOffset(ZoneOffset.UTC), postId);
        em.clear();
    }

    private List<String> statuses(long postId) {
        em.flush();
        return jdbc.queryForList("select status from attendances where post_id = ? order by user_id", String.class,
                postId);
    }

    private static String path(long postId) {
        return "/v1/posts/" + postId + "/attendance";
    }

    private ResultActions view(long postId, long userId) throws Exception {
        return mvc.perform(as(get(path(postId)), userId));
    }

    private ResultActions open(long postId, long userId, double latitude) throws Exception {
        return send(post(path(postId) + "/qr"), userId, "{\"latitude\": " + latitude + ", \"longitude\": " + LNG + "}");
    }

    private ResultActions checkIn(long postId, long userId, String token) throws Exception {
        return send(post(path(postId) + "/check-in"), userId, "{\"token\": \"" + token + "\"}");
    }

    private ResultActions report(long postId, long userId) throws Exception {
        return mvc.perform(as(post(path(postId) + "/host-absent"), userId));
    }

    private static String token(ResultActions result) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.token");
    }

    private ResultActions send(MockHttpServletRequestBuilder request, long userId, String body) throws Exception {
        return mvc.perform(as(request, userId).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, long userId) {
        return request.header("Authorization", "Bearer " + tokenProvider.issueAccess(userId).value());
    }

    private static void rejected(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }
}
