package com.example.own.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.support.UserRows;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.Map;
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

/** GET·PUT /v1/me/notification-settings (contracts/api/05-mypage-notification.md, FR-NOTI-06, BR-26). */
@SpringBootTest
@Transactional
class NotificationSettingControllerTest {

    static final String ALL_ON = """
            {"participationConfirmed":true,"scheduleChanged":true,"postCancelled":true,
             "participationCancelled":true,"postClosed":true,"messageRequest":true,"chatBanner":true,"alliance":true,
             "clubJoinRequest":true,"clubJoinResult":true,"clubKicked":true,"clubRoleChanged":true,
             "attendanceRequested":true,"attendanceNoShow":true,"gameReview":true,"ownLevelChanged":true,
             "moderation":true,"timeoutRelease":true,"autoPromotionSent":true,"postShortage":true,"promotedPost":true,"clubPromotion":true,"videoAnalysis":true}""";

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    JwtTokenProvider tokenProvider;

    @PersistenceContext
    EntityManager entityManager;

    MockMvc mvc;
    long meId;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        meId = UserRows.insert(jdbc, "셔틀콕");
    }

    @Test
    void 저장한_적_없으면_모두_켜져_있다() throws Exception {
        get(meId).andExpect(status().isOk()).andExpect(content().json(ALL_ON, true));
        assertThat(rows()).isZero();
    }

    @Test
    void 끌_수_있는_알림을_끄고_바뀐_설정을_준다() throws Exception {
        String body = """
                {"participationConfirmed":true,"scheduleChanged":true,"postCancelled":false,
                 "participationCancelled":false,"postClosed":true,"messageRequest":false,"chatBanner":false,"alliance":false,
                 "clubJoinRequest":false,"clubJoinResult":false,"clubKicked":true,"clubRoleChanged":true,
                 "attendanceRequested":true,"attendanceNoShow":true,"gameReview":false,"ownLevelChanged":false,
                 "moderation":true,"timeoutRelease":false,"autoPromotionSent":false,"postShortage":false,"promotedPost":false,"clubPromotion":false,"videoAnalysis":false}""";

        put(meId, body).andExpect(status().isOk()).andExpect(content().json(body, true));
        get(meId).andExpect(content().json(body, true));

        entityManager.flush();
        Map<String, Object> row = jdbc.queryForMap("select * from notification_settings where user_id = ?", meId);
        assertThat(row.get("post_cancelled")).isEqualTo(false);
        assertThat(row.get("participation_cancelled")).isEqualTo(false);
        assertThat(row.get("post_closed")).isEqualTo(true);
        assertThat(row.get("message_request")).isEqualTo(false);
        assertThat(row.get("chat_banner")).isEqualTo(false);
        assertThat(row.get("alliance")).isEqualTo(false);
        assertThat(row.get("club_join_request")).isEqualTo(false);
        assertThat(row.get("club_join_result")).isEqualTo(false);
        assertThat(row.get("game_review")).isEqualTo(false);
        assertThat(row.get("own_level_changed")).isEqualTo(false);
        assertThat(row.get("timeout_release")).isEqualTo(false);
        assertThat(row.get("post_shortage")).isEqualTo(false);
    }

    @Test
    void 새_칸을_모르는_앱이_빼고_보내면_저장된_값을_지킨다() throws Exception {
        String old = ALL_ON.substring(0, ALL_ON.indexOf(",\"alliance\"")) + "}";
        put(meId, old).andExpect(status().isOk()).andExpect(content().json(ALL_ON, true));

        String off = ALL_ON.replace("\"alliance\":true", "\"alliance\":false")
                .replace("\"clubJoinRequest\":true", "\"clubJoinRequest\":false")
                .replace("\"clubJoinResult\":true", "\"clubJoinResult\":false")
                .replace("\"gameReview\":true", "\"gameReview\":false")
                .replace("\"ownLevelChanged\":true", "\"ownLevelChanged\":false")
                .replace("\"timeoutRelease\":true", "\"timeoutRelease\":false")
                .replace("\"postShortage\":true", "\"postShortage\":false");
        put(meId, off).andExpect(status().isOk());
        put(meId, old).andExpect(status().isOk()).andExpect(content().json(off, true));
    }

    @Test
    void 다시_바꾸면_같은_줄을_고친다() throws Exception {
        put(meId, ALL_ON.replace("\"postClosed\":true", "\"postClosed\":false")).andExpect(status().isOk());
        put(meId, ALL_ON).andExpect(status().isOk()).andExpect(content().json(ALL_ON, true));

        assertThat(rows()).isEqualTo(1);
    }

    @Test
    void 필수_알림을_끄면_400_REQUIRED_NOTIFICATION이고_아무것도_바뀌지_않는다() throws Exception {
        put(meId, ALL_ON.replace("\"participationConfirmed\":true", "\"participationConfirmed\":false")
                .replace("\"chatBanner\":true", "\"chatBanner\":false"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REQUIRED_NOTIFICATION"));
        for (String required : new String[] {"scheduleChanged", "clubKicked", "clubRoleChanged",
                "attendanceRequested", "attendanceNoShow", "moderation"}) {
            put(meId, ALL_ON.replace("\"" + required + "\":true", "\"" + required + "\":false"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("REQUIRED_NOTIFICATION"));
        }

        assertThat(rows()).isZero();
        get(meId).andExpect(content().json(ALL_ON, true));
    }

    @Test
    void 저장된_설정이_있을_때_필수_알림을_끄면_이전_값이_그대로다() throws Exception {
        String saved = ALL_ON.replace("\"postClosed\":true", "\"postClosed\":false");
        put(meId, saved).andExpect(status().isOk());

        put(meId, ALL_ON.replace("\"scheduleChanged\":true", "\"scheduleChanged\":false"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REQUIRED_NOTIFICATION"));

        get(meId).andExpect(content().json(saved, true));
    }

    @Test
    void 필수_알림을_끄면서_다른_칸이_비면_INVALID_REQUEST가_먼저다() throws Exception {
        put(meId, ALL_ON.replace("\"participationConfirmed\":true", "\"participationConfirmed\":false")
                .replace("\"chatBanner\":true", "\"chatBanner\":null"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    void 칸이_빠지거나_형식이_틀리면_400_INVALID_REQUEST() throws Exception {
        for (String body : new String[] {
                ALL_ON.replace("\"chatBanner\":true", "\"chatBanner\":null"),
                ALL_ON.replace(",\"messageRequest\":true", ""),
                ALL_ON.replace("\"postClosed\":true", "\"postClosed\":\"yes\""),
                "{}",
                "not json"}) {
            put(meId, body).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        }
    }

    @Test
    void 남의_설정은_건드리지_않는다() throws Exception {
        long otherId = UserRows.insert(jdbc, "스매시");

        put(meId, ALL_ON.replace("\"messageRequest\":true", "\"messageRequest\":false")).andExpect(status().isOk());

        get(otherId).andExpect(jsonPath("$.messageRequest").value(true));
    }

    @Test
    void 토큰이_없으면_401() throws Exception {
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .get("/v1/me/notification-settings"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .put("/v1/me/notification-settings").contentType(MediaType.APPLICATION_JSON).content(ALL_ON))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void 토큰의_회원이_DB에_없으면_404_USER_NOT_FOUND() throws Exception {
        get(Long.MAX_VALUE).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
        put(Long.MAX_VALUE, ALL_ON).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
    }

    private int rows() {
        entityManager.flush();
        return jdbc.queryForObject("select count(*) from notification_settings where user_id = ?", Integer.class,
                meId);
    }

    private ResultActions get(long userId) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .get("/v1/me/notification-settings").header("Authorization", bearer(userId)));
    }

    private ResultActions put(long userId, String body) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .put("/v1/me/notification-settings").header("Authorization", bearer(userId))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private String bearer(long userId) {
        return "Bearer " + tokenProvider.issueAccess(userId).value();
    }
}
