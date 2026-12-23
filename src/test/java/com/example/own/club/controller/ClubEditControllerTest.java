package com.example.own.club.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.doReturn;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.club.domain.ClubJoinType;
import com.example.own.club.domain.ClubRole;
import com.example.own.club.repository.ClubRepository;
import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.support.ClubRows;
import com.example.own.support.UserRows;
import jakarta.persistence.EntityManager;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** contracts/api/09-club.md의 PATCH /v1/clubs/{clubId}. 클럽장, 운영진, 멤버가 한 명씩 있는 클럽(정원 30)에서 시작한다. */
@SpringBootTest(properties = "own.s3.bucket=own-test")
@Transactional
class ClubEditControllerTest {

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    JwtTokenProvider tokenProvider;

    @Autowired
    EntityManager em;

    @MockitoSpyBean
    ClubRepository clubs;

    MockMvc mvc;
    long leaderId;
    long staffId;
    long memberId;
    long clubId;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        leaderId = UserRows.insert(jdbc, "셔틀콕");
        staffId = UserRows.insert(jdbc, "운영진");
        memberId = UserRows.insert(jdbc, "스매시");
        clubId = ClubRows.insert(jdbc, "Own Club", leaderId, 30, ClubJoinType.APPROVAL);
        ClubRows.addMember(jdbc, clubId, staffId, ClubRole.STAFF);
        ClubRows.addMember(jdbc, clubId, memberId, ClubRole.MEMBER);
        jdbc.update("update clubs set description = '처음 소개', image_url = ? where id = ?", imageOf(leaderId), clubId);
    }

    private static String imageOf(long ownerId) {
        return "https://own-test.s3.ap-northeast-2.amazonaws.com/club/" + ownerId + "_1734400000_a.jpg";
    }

    private ResultActions edit(long asUser, String json) throws Exception {
        return mvc.perform(patch("/v1/clubs/{clubId}", clubId)
                .header("Authorization", "Bearer " + tokenProvider.issueAccess(asUser).value())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    /** 저장된 클럽. 서비스가 엔티티만 바꾸고 아직 DB에 쓰지 않은 값도 보이게 먼저 flush한다. */
    private Map<String, Object> row() {
        em.flush();
        return jdbc.queryForMap("select * from clubs where id = ?", clubId);
    }

    /** 실패하고, 클럽은 하나도 바뀌지 않아야 한다. */
    private void assertRejected(long asUser, String json, int status, String code) throws Exception {
        Map<String, Object> before = row();
        edit(asUser, json).andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
        assertThat(row()).isEqualTo(before);
    }

    @Test
    void 클럽장은_모든_정보를_바꿀_수_있고_바뀐_ClubDetail을_받는다() throws Exception {
        edit(leaderId, """
                { "name": " 새 이름 ", "region": "12210", "description": "새 소개", "capacity": 40, "joinType": "INSTANT" }
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("새 이름"))
                .andExpect(jsonPath("$.region").value("12210"))
                .andExpect(jsonPath("$.description").value("새 소개"))
                .andExpect(jsonPath("$.capacity").value(40))
                .andExpect(jsonPath("$.joinType").value("INSTANT"))
                .andExpect(jsonPath("$.memberCount").value(3))
                .andExpect(jsonPath("$.leader.userId").value(leaderId))
                .andExpect(jsonPath("$.myRole").value("LEADER"));

        assertThat(row()).containsEntry("name", "새 이름").containsEntry("name_key", "새이름").containsEntry("capacity", 40);
    }

    @Test
    void 운영진도_바꿀_수_있다() throws Exception {
        edit(staffId, "{ \"capacity\": 40 }").andExpect(status().isOk())
                .andExpect(jsonPath("$.capacity").value(40))
                .andExpect(jsonPath("$.myRole").value("STAFF"));
    }

    @Test
    void 일반_멤버와_멤버가_아닌_사람은_403_NOT_CLUB_STAFF() throws Exception {
        assertRejected(memberId, "{ \"capacity\": 40 }", 403, "NOT_CLUB_STAFF");
        assertRejected(UserRows.insert(jdbc, "구경꾼"), "{ \"capacity\": 40 }", 403, "NOT_CLUB_STAFF");
    }

    @Test
    void 다른_클럽의_클럽장도_403_NOT_CLUB_STAFF() throws Exception {
        long otherLeader = UserRows.insert(jdbc, "옆클럽장");
        ClubRows.insert(jdbc, "옆 클럽", otherLeader, 30, ClubJoinType.INSTANT);

        assertRejected(otherLeader, "{ \"capacity\": 40 }", 403, "NOT_CLUB_STAFF");
    }

    @Test
    void 로그인하지_않으면_401_UNAUTHORIZED() throws Exception {
        mvc.perform(patch("/v1/clubs/{clubId}", clubId).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void 없는_클럽이면_404_CLUB_NOT_FOUND() throws Exception {
        clubId = 999_999;
        edit(leaderId, "{ \"capacity\": 40 }").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CLUB_NOT_FOUND"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", """
            { "name": null, "region": null, "description": null, "imageUrl": null, "capacity": null, "joinType": null,
              "sport": null, "sportOther": null }
            """})
    void 빼거나_null을_보낸_필드는_그대로다(String json) throws Exception {
        Map<String, Object> before = row();

        edit(leaderId, json).andExpect(status().isOk()).andExpect(jsonPath("$.description").value("처음 소개"));

        assertThat(row()).isEqualTo(before);
    }

    @Test
    void 소개와_사진은_빈_문자열을_보내면_지운다() throws Exception {
        edit(leaderId, "{ \"description\": \"\", \"imageUrl\": \"\" }").andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value(nullValue()))
                .andExpect(jsonPath("$.imageUrl").value(nullValue()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{ \"sport\": \"SOCCER\", \"capacity\": 40 }", "{ \"sport\": \"BADMINTON\" }",
            "{ \"sportOther\": \"스쿼시\" }"})
    void 종목을_보내면_400_INVALID_REQUEST(String json) throws Exception {
        assertRejected(leaderId, json, 400, "INVALID_REQUEST");
    }

    @Test
    void 정원은_현재_인원까지_줄일_수_있고_더_줄이면_409_CLUB_CAPACITY_BELOW_MEMBERS() throws Exception {
        assertRejected(leaderId, "{ \"capacity\": 2 }", 409, "CLUB_CAPACITY_BELOW_MEMBERS");

        edit(leaderId, "{ \"capacity\": 3 }").andExpect(status().isOk()).andExpect(jsonPath("$.capacity").value(3));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 101})
    void 정원이_2명부터_100명을_벗어나면_400_INVALID_CLUB_CAPACITY(int capacity) throws Exception {
        assertRejected(leaderId, "{ \"capacity\": " + capacity + " }", 400, "INVALID_CLUB_CAPACITY");
    }

    @Test
    void 다른_클럽이_쓰는_이름이면_409_CLUB_NAME_DUPLICATED() throws Exception {
        ClubRows.insert(jdbc, "Smash Club", memberId, 30, ClubJoinType.INSTANT);

        assertRejected(leaderId, "{ \"name\": \"smashclub\" }", 409, "CLUB_NAME_DUPLICATED");
    }

    @Test
    void 확인한_뒤에_같은_이름이_먼저_저장돼도_409_CLUB_NAME_DUPLICATED() throws Exception {
        ClubRows.insert(jdbc, "Smash Club", memberId, 30, ClubJoinType.INSTANT);
        // 동시에 바꿔서 중복 확인을 둘 다 통과한 상황. DB 유니크 제약이 막는다
        doReturn(false).when(clubs).existsByNameKey("smashclub");

        edit(leaderId, "{ \"name\": \"Smash Club\" }").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CLUB_NAME_DUPLICATED"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Own Club", "OWN CLUB", "OwnClub"})
    void 내_클럽_이름의_대소문자나_띄어쓰기만_바꾸는_것은_된다(String name) throws Exception {
        edit(leaderId, "{ \"name\": \"" + name + "\" }").andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value(name));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{ \"name\": \"\" }", "{ \"name\": \"북\" }", "{ \"region\": \"SEOUL\" }", "{ \"region\": \"DONG_GU\" }", "{ \"region\": \"99999\" }", "{ \"joinType\": \"INVITE\" }"})
    void 틀린_값이면_400_INVALID_REQUEST(String json) throws Exception {
        assertRejected(leaderId, json, 400, "INVALID_REQUEST");
    }

    @Test
    void 소개가_150자를_넘으면_400_INVALID_REQUEST() throws Exception {
        assertRejected(leaderId, "{ \"description\": \"" + "가".repeat(151) + "\" }", 400, "INVALID_REQUEST");
    }

    @Test
    void 여러_필드_중_하나라도_틀리면_아무것도_바뀌지_않는다() throws Exception {
        assertRejected(leaderId, "{ \"name\": \"새 이름\", \"capacity\": 2 }", 409, "CLUB_CAPACITY_BELOW_MEMBERS");
    }

    @Test
    void 사진은_고치는_본인이_올린_것만_된다() throws Exception {
        assertRejected(staffId, "{ \"imageUrl\": \"" + imageOf(memberId) + "\" }", 400, "INVALID_REQUEST");

        edit(staffId, "{ \"imageUrl\": \"" + imageOf(staffId) + "\" }").andExpect(status().isOk())
                .andExpect(jsonPath("$.imageUrl").value(imageOf(staffId)));
    }

    @Test
    void 클럽장이_올린_지금_사진을_운영진이_그대로_다시_보내도_된다() throws Exception {
        edit(staffId, "{ \"imageUrl\": \"" + imageOf(leaderId) + "\", \"capacity\": 40 }").andExpect(status().isOk())
                .andExpect(jsonPath("$.imageUrl").value(imageOf(leaderId)))
                .andExpect(jsonPath("$.capacity").value(40));
    }
}
