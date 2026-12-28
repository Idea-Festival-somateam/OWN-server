package com.example.own.attendance.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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

/** 출석 보기·기록, 대리인, 해체 막기 (PRD v2 BR-42, BR-47, BR-54~57). */
@SpringBootTest
@Transactional
class AttendanceControllerTest {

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
    long leader;
    long staff;
    long member;
    long bystander;
    long outsider;
    long clubId;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        leader = UserRows.insert(jdbc, "클럽장");
        staff = UserRows.insert(jdbc, "운영진");
        member = UserRows.insert(jdbc, "멤버");
        bystander = UserRows.insert(jdbc, "구경꾼");
        outsider = UserRows.insert(jdbc, "외부인");
        clubId = ClubRows.insert(jdbc, "북구셔틀콕", leader, 20, ClubJoinType.INSTANT);
        ClubRows.addMember(jdbc, clubId, staff, ClubRole.STAFF);
        ClubRows.addMember(jdbc, clubId, member, ClubRole.MEMBER);
        ClubRows.addMember(jdbc, clubId, bystander, ClubRole.MEMBER);
    }

    // --- 보기 ---

    @Test
    void 기록_전에는_상태가_null이고_작성자부터_신청한_순서로_보인다() throws Exception {
        long postId = clubPost(staff, outsider, member);

        view(postId, member)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.postId").value(postId))
                .andExpect(jsonPath("$.recordedAt").value(nullValue()))
                .andExpect(jsonPath("$.autoRecorded").value(false))
                .andExpect(jsonPath("$.canRecord").value(false))
                .andExpect(jsonPath("$.canSetDeputy").value(false))
                .andExpect(jsonPath("$.deputy").value(nullValue()))
                .andExpect(jsonPath("$.participants.length()").value(3))
                .andExpect(jsonPath("$.participants[0].userId").value(staff))
                .andExpect(jsonPath("$.participants[0].nickname").value("운영진"))
                .andExpect(jsonPath("$.participants[0].isAuthor").value(true))
                .andExpect(jsonPath("$.participants[1].userId").value(outsider))
                .andExpect(jsonPath("$.participants[1].isAuthor").value(false))
                .andExpect(jsonPath("$.participants[*].status").value(everyItem(nullValue())))
                .andExpect(jsonPath("$.participants[*].deputyCandidate").value(everyItem(nullValue())));
    }

    @Test
    void 참가하지_않은_클럽_멤버도_보지만_둘_다_아닌_사람은_못_본다() throws Exception {
        long postId = clubPost(staff, member);

        view(postId, bystander).andExpect(status().isOk());
        rejected(view(postId, outsider), 403, "NOT_CLUB_MEMBER");
        rejected(view(999999, member), 404, "POST_NOT_FOUND");
        mvc.perform(get(path(postId))).andExpect(status().isUnauthorized());
    }

    @Test
    void 취소된_글에는_기록이_없다() throws Exception {
        long cancelled = clubPost(leader, member);
        mvc.perform(as(post("/v1/posts/" + cancelled + "/cancel"), leader)).andExpect(status().isOk());
        end(cancelled, Duration.ofHours(1));

        rejected(view(cancelled, leader), 409, "NO_GAME_RECORD");
        rejected(record(cancelled, leader, item(leader, "PRESENT")), 409, "NO_GAME_RECORD");
        rejected(assign(cancelled, leader, member), 409, "NO_GAME_RECORD");
        rejected(dismiss(cancelled, leader), 409, "NO_GAME_RECORD");
        assertThat(count("select count(*) from attendances")).isZero();
    }

    @Test
    void 개인_모집글은_방장이_고치고_대리인은_없으며_참가자만_본다() throws Exception {
        long personal = create(leader, "");
        join(personal, member);
        end(personal, Duration.ofHours(1));

        rejected(view(personal, outsider), 403, "FORBIDDEN");
        view(personal, member).andExpect(status().isOk()).andExpect(jsonPath("$.canRecord").value(false));
        rejected(record(personal, member, item(leader, "PRESENT"), item(member, "PRESENT")),
                403, "NOT_ATTENDANCE_RECORDER");
        rejected(assign(personal, leader, member), 409, "NO_GAME_RECORD");
        record(personal, leader, item(leader, "PRESENT"), item(member, "LATE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.participants[1].status").value("LATE"));
    }

    // --- 기록 ---

    @Test
    void 참가한_클럽장이_자기를_포함한_전원을_기록하고_고친다() throws Exception {
        long postId = clubPost(leader, member, outsider);
        end(postId, Duration.ofHours(1));
        view(postId, leader).andExpect(jsonPath("$.canRecord").value(true));

        String first = record(postId, leader, item(leader, "PRESENT"), item(member, "LATE"), item(outsider, "NO_SHOW"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.autoRecorded").value(false))
                .andExpect(jsonPath("$.participants[0].status").value("PRESENT"))
                .andExpect(jsonPath("$.participants[1].status").value("LATE"))
                .andExpect(jsonPath("$.participants[2].status").value("NO_SHOW"))
                .andReturn().getResponse().getContentAsString();
        String recordedAt = JsonPath.read(first, "$.recordedAt");
        assertThat(recordedAt).endsWith("+09:00");

        record(postId, leader, item(leader, "PRESENT"), item(member, "PRESENT"), item(outsider, "EXCUSED"))
                .andExpect(status().isOk());
        em.flush();
        em.clear();
        view(postId, outsider)
                // 고쳐도 처음 저장한 시간이 그대로라 평가 기한이 바뀌지 않는다
                .andExpect(jsonPath("$.recordedAt").value(recordedAt))
                .andExpect(jsonPath("$.participants[1].status").value("PRESENT"))
                .andExpect(jsonPath("$.participants[2].status").value("EXCUSED"));
        assertThat(count("select count(*) from attendances where post_id = " + postId)).isEqualTo(3);
    }

    @Test
    void 담당이_아니면_기록할_수_없다() throws Exception {
        long withLeader = clubPost(staff, leader, member);
        end(withLeader, Duration.ofHours(1));
        long withoutLeader = clubPost(staff, member);
        end(withoutLeader, Duration.ofHours(1));

        rejected(record(withLeader, staff, item(staff, "PRESENT"), item(leader, "PRESENT"), item(member, "PRESENT")),
                403, "NOT_ATTENDANCE_RECORDER");
        // 클럽장도 참가자가 아니면 직접 기록하지 못하고, 대리인이 없으면 아무도 못 한다
        for (long userId : new long[] {leader, staff, member, outsider}) {
            rejected(record(withoutLeader, userId, item(staff, "PRESENT"), item(member, "PRESENT")),
                    403, "NOT_ATTENDANCE_RECORDER");
        }
    }

    @Test
    void 모임이_끝나기_전과_48시간_뒤에는_기록할_수_없다() throws Exception {
        long postId = clubPost(leader, member);
        String[] all = {item(leader, "PRESENT"), item(member, "NO_SHOW")};

        rejected(record(postId, leader, all), 409, "POST_NOT_ENDED");
        end(postId, Duration.ofHours(47));
        record(postId, leader, all).andExpect(status().isOk());
        end(postId, Duration.ofHours(48));
        rejected(record(postId, leader, all), 409, "ATTENDANCE_DEADLINE_PASSED");
        view(postId, leader)
                .andExpect(jsonPath("$.canRecord").value(false))
                .andExpect(jsonPath("$.autoRecorded").value(false))
                .andExpect(jsonPath("$.participants[1].status").value("NO_SHOW"));
    }

    @Test
    void 참가자_전원이_한_번씩_있어야_하고_아니면_하나도_저장하지_않는다() throws Exception {
        long postId = clubPost(leader, member);
        end(postId, Duration.ofHours(1));

        rejected(record(postId, leader, item(leader, "PRESENT")), 400, "INVALID_REQUEST");
        rejected(record(postId, leader, item(leader, "PRESENT"), item(member, "PRESENT"), item(bystander, "PRESENT")),
                400, "INVALID_REQUEST");
        rejected(record(postId, leader, item(leader, "PRESENT"), item(member, "PRESENT"), item(member, "LATE")),
                400, "INVALID_REQUEST");
        rejected(record(postId, leader, item(leader, "PRESENT"), item(member, "SLEPT")), 400, "INVALID_REQUEST");
        rejected(record(postId, leader, item(leader, "PRESENT"), "null"), 400, "INVALID_REQUEST");
        rejected(record(postId, leader, item(leader, "PRESENT"), "{\"userId\": " + member + "}"), 400, "INVALID_REQUEST");
        rejected(send(put(path(postId)), leader, "{}"), 400, "INVALID_REQUEST");

        em.flush();
        assertThat(count("select count(*) from attendances")).isZero();
        assertThat(count("select count(*) from attendance_sheets where recorded_at is not null")).isZero();
    }

    @Test
    void 클럽을_떠난_작성자도_참가자로_기록한다() throws Exception {
        long postId = clubPost(staff, leader);
        mvc.perform(as(delete("/v1/clubs/" + clubId + "/members/" + staff), leader)).andExpect(status().isNoContent());
        end(postId, Duration.ofHours(1));

        rejected(record(postId, leader, item(leader, "PRESENT")), 400, "INVALID_REQUEST");
        record(postId, leader, item(leader, "PRESENT"), item(staff, "NO_SHOW")).andExpect(status().isOk());
        view(postId, staff).andExpect(status().isOk());
    }

    @Test
    void QR을_띄우지_않은_모임은_출석을_기록할_수_없다() throws Exception {
        long postId = clubPost(leader, member);
        end(postId, Duration.ofHours(1));
        sql("delete from attendance_sheets where post_id = ?", postId);

        view(postId, leader).andExpect(jsonPath("$.canRecord").value(false));
        rejected(record(postId, leader, item(leader, "PRESENT"), item(member, "PRESENT")),
                409, "ATTENDANCE_QR_NOT_OPENED");
        assertThat(count("select count(*) from attendances")).isZero();
    }

    // --- 대리인 ---

    @Test
    void 참가하지_않는_클럽장이_대리인을_정하면_대리인만_기록한다() throws Exception {
        long postId = clubPost(staff, member, outsider);
        view(postId, leader)
                .andExpect(jsonPath("$.canSetDeputy").value(true))
                .andExpect(jsonPath("$.participants[0].deputyCandidate").value(true))
                .andExpect(jsonPath("$.participants[1].deputyCandidate").value(true))
                .andExpect(jsonPath("$.participants[2].deputyCandidate").value(false));

        // 모임이 끝나기 전에도 정할 수 있고, 바꿀 수 있다
        assign(postId, leader, staff).andExpect(status().isOk()).andExpect(jsonPath("$.deputy.userId").value(staff));
        assign(postId, leader, member).andExpect(status().isOk())
                .andExpect(jsonPath("$.deputy.userId").value(member))
                .andExpect(jsonPath("$.deputy.nickname").value("멤버"))
                .andExpect(jsonPath("$.canRecord").value(false));
        assign(postId, leader, member).andExpect(status().isOk());
        end(postId, Duration.ofHours(1));

        String[] all = {item(staff, "PRESENT"), item(member, "PRESENT"), item(outsider, "LATE")};
        view(postId, member).andExpect(jsonPath("$.canRecord").value(true))
                .andExpect(jsonPath("$.canSetDeputy").value(false));
        rejected(record(postId, staff, all), 403, "NOT_ATTENDANCE_RECORDER");
        rejected(record(postId, leader, all), 403, "NOT_ATTENDANCE_RECORDER");
        record(postId, member, all).andExpect(status().isOk());
    }

    @Test
    void 대리인은_참가자이면서_클럽_멤버여야_한다() throws Exception {
        long postId = clubPost(staff, member, outsider);

        rejected(assign(postId, leader, outsider), 400, "INVALID_DEPUTY");
        rejected(assign(postId, leader, bystander), 400, "INVALID_DEPUTY");
        rejected(assign(postId, leader, leader), 400, "INVALID_DEPUTY");
        rejected(assign(postId, leader, 999999), 400, "INVALID_DEPUTY");
        rejected(send(put(path(postId) + "/deputy"), leader, "{}"), 400, "INVALID_REQUEST");
    }

    @Test
    void 클럽장만_대리인을_정하고_클럽장이_참가하면_정할_수_없다() throws Exception {
        long postId = clubPost(staff, member);
        rejected(assign(postId, staff, member), 403, "NOT_CLUB_LEADER");
        rejected(assign(postId, outsider, member), 403, "NOT_CLUB_LEADER");
        rejected(dismiss(postId, staff), 403, "NOT_CLUB_LEADER");

        long withLeader = clubPost(staff, member, leader);
        rejected(assign(withLeader, leader, member), 409, "LEADER_IS_PARTICIPANT");
    }

    @Test
    void 대리인을_해제하면_기록하지_못하고_저장한_출석은_남는다() throws Exception {
        long postId = clubPost(staff, member);
        dismiss(postId, leader).andExpect(status().isOk());
        assign(postId, leader, member).andExpect(status().isOk());
        end(postId, Duration.ofHours(1));
        record(postId, member, item(staff, "LATE"), item(member, "PRESENT")).andExpect(status().isOk());

        dismiss(postId, leader).andExpect(status().isOk())
                .andExpect(jsonPath("$.deputy").value(nullValue()))
                .andExpect(jsonPath("$.participants[0].status").value("LATE"));

        rejected(record(postId, member, item(staff, "PRESENT"), item(member, "PRESENT")),
                403, "NOT_ATTENDANCE_RECORDER");
    }

    @Test
    void 기한이_지나면_대리인을_바꿀_수_없다() throws Exception {
        long postId = clubPost(staff, member);
        end(postId, Duration.ofHours(48));

        rejected(assign(postId, leader, member), 409, "ATTENDANCE_DEADLINE_PASSED");
        rejected(dismiss(postId, leader), 409, "ATTENDANCE_DEADLINE_PASSED");
        view(postId, leader).andExpect(jsonPath("$.canSetDeputy").value(false));
    }

    @Test
    void 대리인이_클럽을_떠나면_다시_가입해도_돌아오지_않는다() throws Exception {
        long postId = clubPost(staff, member);
        assign(postId, leader, member).andExpect(status().isOk());

        mvc.perform(as(delete("/v1/clubs/" + clubId + "/members/me"), member)).andExpect(status().isNoContent());
        view(postId, leader).andExpect(jsonPath("$.deputy").value(nullValue()))
                .andExpect(jsonPath("$.participants[1].deputyCandidate").value(false));

        em.flush();
        ClubRows.addMember(jdbc, clubId, member, ClubRole.MEMBER);
        em.clear();
        view(postId, leader).andExpect(jsonPath("$.deputy").value(nullValue()))
                .andExpect(jsonPath("$.participants[1].deputyCandidate").value(true));
    }

    @Test
    void 대리인이_참가를_취소하면_다시_참가해도_돌아오지_않는다() throws Exception {
        long postId = clubPost(staff, member);
        assign(postId, leader, member).andExpect(status().isOk());

        mvc.perform(as(delete("/v1/posts/" + postId + "/participations/me"), member)).andExpect(status().isOk());
        view(postId, leader).andExpect(jsonPath("$.deputy").value(nullValue()));

        join(postId, member);
        view(postId, leader).andExpect(jsonPath("$.deputy").value(nullValue()));
    }

    @Test
    void 클럽장이_참가하면_대리인은_없어지고_클럽장이_기록한다() throws Exception {
        long postId = clubPost(staff, member);
        assign(postId, leader, member).andExpect(status().isOk());

        join(postId, leader);
        view(postId, leader).andExpect(jsonPath("$.deputy").value(nullValue()))
                .andExpect(jsonPath("$.canSetDeputy").value(false));
        em.flush();
        em.clear();
        assertThat(count("select count(*) from attendance_sheets where deputy_user_id is not null")).isZero();
        end(postId, Duration.ofHours(1));
        view(postId, leader).andExpect(jsonPath("$.canRecord").value(true));
        view(postId, member).andExpect(jsonPath("$.canRecord").value(false));
    }

    @Test
    void 참가한_사람에게_클럽장을_넘기면_새_클럽장이_기록한다() throws Exception {
        long postId = clubPost(staff, member);
        assign(postId, leader, staff).andExpect(status().isOk());
        send(put("/v1/clubs/" + clubId + "/leader"), leader, "{\"userId\": " + member + "}").andExpect(status().isOk());
        end(postId, Duration.ofHours(1));

        rejected(record(postId, staff, item(staff, "PRESENT"), item(member, "PRESENT")),
                403, "NOT_ATTENDANCE_RECORDER");
        record(postId, member, item(staff, "PRESENT"), item(member, "PRESENT")).andExpect(status().isOk());
    }

    @Test
    void 모집글을_지우면_대리인도_지운다() throws Exception {
        long postId = clubPost(staff);
        assign(postId, leader, staff).andExpect(status().isOk());

        mvc.perform(as(delete("/v1/posts/" + postId), leader)).andExpect(status().isNoContent());

        em.flush();
        assertThat(count("select count(*) from attendance_sheets")).isZero();
    }

    // --- 해체 ---

    @Test
    void 출석_기록_기한이나_평가_기한이_남으면_해체할_수_없다() throws Exception {
        long postId = clubPost(leader, member);

        // 기록 기한이 남았다
        end(postId, Duration.ofHours(1));
        rejected(disband(), 409, "CLUB_HAS_OPEN_RECORDS");
        // 기록하지 않고 기한이 지나 평가가 열렸다
        end(postId, Duration.ofHours(95));
        rejected(disband(), 409, "CLUB_HAS_OPEN_RECORDS");

        end(postId, Duration.ofHours(96));
        disband().andExpect(status().isNoContent());
    }

    @Test
    void 일찍_기록했으면_평가_기한이_끝난_뒤에_해체할_수_있다() throws Exception {
        long postId = clubPost(leader, member);
        end(postId, Duration.ofHours(1));
        record(postId, leader, item(leader, "PRESENT"), item(member, "PRESENT")).andExpect(status().isOk());
        end(postId, Duration.ofHours(50));
        rejected(disband(), 409, "CLUB_HAS_OPEN_RECORDS");

        sql("update attendance_sheets set recorded_at = ? where post_id = ?", ago(Duration.ofHours(48)), postId);
        disband().andExpect(status().isNoContent());
        em.flush();
        em.clear();
        // 해체해도 참가자는 기록을 볼 수 있다
        view(postId, member).andExpect(status().isOk()).andExpect(jsonPath("$.participants[1].status").value("PRESENT"));
        rejected(view(postId, bystander), 403, "NOT_CLUB_MEMBER");
    }

    // --- 도우미 ---

    private static String path(long postId) {
        return "/v1/posts/" + postId + "/attendance";
    }

    private ResultActions view(long postId, long userId) throws Exception {
        return mvc.perform(as(get(path(postId)), userId));
    }

    private static String item(long userId, String status) {
        return "{\"userId\": %d, \"status\": \"%s\"}".formatted(userId, status);
    }

    private ResultActions record(long postId, long userId, String... items) throws Exception {
        return send(put(path(postId)), userId, "{\"records\": [" + String.join(",", items) + "]}");
    }

    private ResultActions assign(long postId, long userId, long deputyId) throws Exception {
        return send(put(path(postId) + "/deputy"), userId, "{\"userId\": " + deputyId + "}");
    }

    private ResultActions dismiss(long postId, long userId) throws Exception {
        return mvc.perform(as(delete(path(postId) + "/deputy"), userId));
    }

    private ResultActions disband() throws Exception {
        return mvc.perform(as(delete("/v1/clubs/" + clubId), leader));
    }

    private ResultActions send(MockHttpServletRequestBuilder request, long userId, String body) throws Exception {
        return mvc.perform(as(request, userId).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private long clubPost(long author, long... participants) throws Exception {
        long postId = create(author, ", \"clubId\": " + clubId + ", \"joinScope\": \"ANYONE\"");
        for (long participant : participants) {
            join(postId, participant);
        }
        return postId;
    }

    private long create(long author, String extra) throws Exception {
        OffsetDateTime start = OffsetDateTime.now().plusDays(3).truncatedTo(ChronoUnit.SECONDS);
        String body = send(post("/v1/posts"), author, """
                {"title": "정기 모임", "sport": "BADMINTON", "region": "%s", "place": "체육관", "startAt": "%s",
                 "endAt": "%s", "capacity": 6, "description": "같이 해요"%s}
                """.formatted(GwangjuRegions.BUK_GU.code(), start, start.plusHours(2), extra))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.postId")).longValue();
    }

    private void join(long postId, long userId) throws Exception {
        mvc.perform(as(post("/v1/posts/" + postId + "/participations"), userId)).andExpect(status().isCreated());
    }

    /** 모임이 그만큼 전에 끝난 것으로 바꾼다. */
    private void end(long postId, Duration before) {
        sql("update posts set start_at = ?, deadline_at = ?, end_at = ? where id = ?",
                ago(before.plusHours(2)), ago(before.plusHours(2)), ago(before), postId);
        // 끝난 모임은 방장이 QR을 띄웠던 것으로 둔다
        if (jdbc.update("update attendance_sheets set qr_token = 't', qr_opened_at = ? where post_id = ?",
                ago(before.plusHours(2)), postId) == 0) {
            sql("insert into attendance_sheets (post_id, auto_recorded, qr_token, qr_opened_at) values (?, false, 't', ?)",
                    postId, ago(before.plusHours(2)));
        }
        em.clear();
    }

    /** 시간대까지 넣어야 H2가 서버의 시간대로 잘못 읽지 않는다. */
    private static OffsetDateTime ago(Duration before) {
        return Instant.now().minus(before).atOffset(ZoneOffset.UTC);
    }

    private MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, long userId) {
        return request.header("Authorization", "Bearer " + tokenProvider.issueAccess(userId).value());
    }

    private static void rejected(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }

    private void sql(String sql, Object... args) {
        em.flush();
        jdbc.update(sql, args);
        em.clear();
    }

    private int count(String sql) {
        return jdbc.queryForObject(sql, Integer.class);
    }
}
