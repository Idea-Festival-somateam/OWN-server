package com.example.own.club.controller;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.club.domain.ClubJoinType;
import com.example.own.club.domain.ClubRole;
import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.support.ClubRows;
import com.example.own.support.UserRows;
import com.example.own.user.domain.Level;
import com.example.own.user.domain.Region;
import com.example.own.user.domain.Sport;
import com.example.own.user.domain.SportPreference;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** contracts/api/09-club.md의 목록·검색, 맞춤 추천, 내 클럽. */
@SpringBootTest
@Transactional
class ClubListControllerTest {

    /** ClubRows가 넣는 클럽의 지역(광주 북구)과 다른 지역 */
    private static final String BUK_GU = "12300";
    private static final String GANGNAM = "11680";

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    JwtTokenProvider tokenProvider;

    MockMvc mockMvc;
    long leader;
    long me;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        leader = UserRows.insert(jdbc, "클럽장");
        me = UserRows.insert(jdbc, "나");
    }

    @Test
    void 비회원도_최근에_만든_순으로_본다() throws Exception {
        club("먼저클럽", "BADMINTON", BUK_GU, 1);
        club("나중클럽", "SOCCER", GANGNAM, 2);

        mockMvc.perform(get("/v1/clubs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].name", contains("나중클럽", "먼저클럽")))
                .andExpect(jsonPath("$.content[0].region").value(GANGNAM))
                .andExpect(jsonPath("$.content[0].memberCount").value(1))
                .andExpect(jsonPath("$.content[0].capacity").value(10))
                .andExpect(jsonPath("$.content[0].joinType").value("INSTANT"))
                .andExpect(jsonPath("$.content[0].description").doesNotExist())
                .andExpect(jsonPath("$.totalElements").value(2));
    }

    @Test
    void 이름_종목_지역으로_거른다() throws Exception {
        club("Night Runners", "RUNNING", BUK_GU, 1);
        club("강남 러너", "RUNNING", GANGNAM, 2);
        club("북구 셔틀콕", "BADMINTON", BUK_GU, 3);
        club("100_클럽", "SOCCER", BUK_GU, 4);

        list("?q=night run").andExpect(jsonPath("$.content[*].name", contains("Night Runners")));
        list("?q=_").andExpect(jsonPath("$.content[*].name", contains("100_클럽")));
        list("?q=%").andExpect(jsonPath("$.content", empty()));
        list("?sport=RUNNING").andExpect(jsonPath("$.content[*].name", contains("강남 러너", "Night Runners")));
        list("?sport=RUNNING,BADMINTON&region=" + BUK_GU)
                .andExpect(jsonPath("$.content[*].name", contains("북구 셔틀콕", "Night Runners")));
    }

    @Test
    void 페이지를_나누고_틀린_값은_400이다() throws Exception {
        club("하나클럽", "SOCCER", BUK_GU, 1);
        club("두클럽", "SOCCER", BUK_GU, 2);

        list("?size=1&page=1")
                .andExpect(jsonPath("$.content[*].name", contains("하나클럽")))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.hasNext").value(false));
        for (String query : new String[] {"?size=0", "?size=51", "?page=-1", "?sport=GOLF", "?region=BUK_GU"}) {
            mockMvc.perform(get("/v1/clubs" + query))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        }
    }

    @Test
    void 추천은_관심_종목과_활동_지역이_모두_맞고_가입하지_않은_클럽만_준다() throws Exception {
        UserRows.insertRegions(jdbc, me, Region.of(BUK_GU));
        UserRows.insertSports(jdbc, me,
                new SportPreference(Sport.BADMINTON, null, Level.BEGINNER),
                new SportPreference(Sport.OTHER, "줄넘기", Level.BEGINNER));
        club("맞는클럽", "BADMINTON", BUK_GU, 1);
        long applied = club("신청한클럽", "BADMINTON", BUK_GU, 2);
        request(applied, me, Instant.now());
        long joined = club("가입한클럽", "BADMINTON", BUK_GU, 3);
        ClubRows.addMember(jdbc, joined, me, ClubRole.MEMBER);
        club("다른지역", "BADMINTON", GANGNAM, 4);
        club("다른종목", "SOCCER", BUK_GU, 5);
        club("기타종목", "OTHER", BUK_GU, 6);

        as("/v1/clubs/recommended")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].name", contains("신청한클럽", "맞는클럽")))
                .andExpect(jsonPath("$.totalElements").value(2));
    }

    @Test
    void 관심_종목이나_활동_지역이_없으면_추천은_비어_있다() throws Exception {
        club("맞는클럽", "BADMINTON", BUK_GU, 1);
        as("/v1/clubs/recommended").andExpect(status().isOk()).andExpect(jsonPath("$.content", empty()));

        UserRows.insertRegions(jdbc, me, Region.of(BUK_GU));
        as("/v1/clubs/recommended").andExpect(jsonPath("$.content", empty()));
    }

    @Test
    void 내_클럽은_최근에_가입한_순이다() throws Exception {
        long first = club("먼저가입", "SOCCER", BUK_GU, 2);
        long second = club("나중가입", "SOCCER", BUK_GU, 1);
        ClubRows.addMember(jdbc, first, me, ClubRole.MEMBER);
        ClubRows.addMember(jdbc, second, me, ClubRole.STAFF);
        jdbc.update("update club_members set joined_at = '2026-12-02 12:00:00+00' where club_id = ? and user_id = ?",
                second, me);

        as("/v1/me/clubs")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].club.name", contains("나중가입", "먼저가입")))
                .andExpect(jsonPath("$.content[0].myRole").value("STAFF"))
                .andExpect(jsonPath("$.content[0].joinedAt").value("2026-12-02T21:00:00+09:00"))
                .andExpect(jsonPath("$.content[0].joinRequest").value(nullValue()))
                .andExpect(jsonPath("$.totalElements").value(2));
    }

    @Test
    void 신청_중인_클럽은_대기_중이고_기한이_남은_것만_최근_신청_순으로_준다() throws Exception {
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        request(club("예전신청", "SOCCER", BUK_GU, 1), me, now.minus(2, ChronoUnit.DAYS));
        request(club("최근신청", "SOCCER", BUK_GU, 2), me, now.minus(1, ChronoUnit.DAYS));
        request(club("만료신청", "SOCCER", BUK_GU, 3), me, now.minus(8, ChronoUnit.DAYS));
        long rejected = club("거절신청", "SOCCER", BUK_GU, 4);
        request(rejected, me, now);
        jdbc.update("update club_join_requests set status = 'REJECTED', pending_user_id = null where club_id = ?",
                rejected);
        request(club("남의신청", "SOCCER", BUK_GU, 5), UserRows.insert(jdbc, "남"), now);

        as("/v1/me/clubs?status=PENDING")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].club.name", contains("최근신청", "예전신청")))
                .andExpect(jsonPath("$.content[0].myRole").value("NONE"))
                .andExpect(jsonPath("$.content[0].joinedAt").value(nullValue()))
                .andExpect(jsonPath("$.content[0].joinRequest.status").value("PENDING"))
                .andExpect(jsonPath("$.totalElements").value(2));
        as("/v1/me/clubs").andExpect(jsonPath("$.content", empty()));
    }

    @Test
    void 추천과_내_클럽은_로그인해야_한다() throws Exception {
        mockMvc.perform(get("/v1/clubs/recommended")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/v1/me/clubs")).andExpect(status().isUnauthorized());
        as("/v1/me/clubs?status=KICKED").andExpect(status().isBadRequest());
    }

    @Test
    void 차단_관계인_사람의_클럽도_목록과_추천에_나온다() throws Exception {
        UserRows.insertRegions(jdbc, me, Region.of(BUK_GU));
        UserRows.insertSports(jdbc, me, new SportPreference(Sport.BADMINTON, null, Level.BEGINNER));
        club("차단클럽", "BADMINTON", BUK_GU, 1);
        jdbc.update("insert into blocks (blocker_id, blocked_id, blocked_at) values (?, ?, '2026-12-01 00:00:00')",
                me, leader);

        as("/v1/clubs").andExpect(jsonPath("$.content[*].name", contains("차단클럽")));
        as("/v1/clubs/recommended").andExpect(jsonPath("$.content[*].name", contains("차단클럽")));
    }

    @Test
    void 지역을_여러_개_보내고_빈_항목은_무시하며_요약_필드를_모두_준다() throws Exception {
        long buk = club("북구클럽", "OTHER", BUK_GU, 1);
        club("강남클럽", "SOCCER", GANGNAM, 2);

        list("?region=" + BUK_GU + "," + GANGNAM)
                .andExpect(jsonPath("$.content[*].name", contains("강남클럽", "북구클럽")));
        list("?sport=OTHER,&region=" + BUK_GU)
                .andExpect(jsonPath("$.content[*].clubId", contains((int) buk)))
                .andExpect(jsonPath("$.content[0].sport").value("OTHER"))
                .andExpect(jsonPath("$.content[0].sportOther").value("줄넘기"))
                .andExpect(jsonPath("$.content[0].imageUrl").value(nullValue()));
    }

    @Test
    void 추천과_내_클럽도_page와_size가_틀리면_400이다() throws Exception {
        for (String url : new String[] {"/v1/clubs?", "/v1/clubs/recommended?", "/v1/me/clubs?"}) {
            for (String query : new String[] {"size=0", "size=51", "page=-1", "page=2147483647"}) {
                as(url + query)
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
            }
        }
    }

    /** 클럽장만 있는 클럽. order가 클수록 나중에 만든 것이다. */
    private long club(String name, String sport, String region, int order) {
        long clubId = ClubRows.insert(jdbc, name, leader, 10, ClubJoinType.INSTANT);
        jdbc.update("update clubs set sport = ?, sport_other = ?, region = ?, created_at = ? where id = ?",
                sport, "OTHER".equals(sport) ? "줄넘기" : null, region,
                Timestamp.valueOf("2026-12-01 00:00:%02d".formatted(order)), clubId);
        return clubId;
    }

    private void request(long clubId, long userId, Instant createdAt) {
        jdbc.update("""
                insert into club_join_requests (club_id, user_id, status, pending_user_id, created_at, expires_at)
                values (?, ?, 'PENDING', ?, ?, ?)
                """, clubId, userId, userId, createdAt.atOffset(java.time.ZoneOffset.UTC),
                createdAt.plus(7, ChronoUnit.DAYS).atOffset(java.time.ZoneOffset.UTC));
    }

    private ResultActions list(String query) throws Exception {
        return mockMvc.perform(get("/v1/clubs" + query)).andExpect(status().isOk());
    }

    private ResultActions as(String url) throws Exception {
        return mockMvc.perform(get(url).header("Authorization", "Bearer " + tokenProvider.issueAccess(me).value()));
    }
}
