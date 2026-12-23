package com.example.own.club.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.own.club.domain.ClubJoinType;
import com.example.own.club.domain.ClubRole;
import com.example.own.event.EventPublisher;
import com.example.own.global.security.jwt.JwtTokenProvider;
import com.example.own.notification.domain.NotificationType;
import com.example.own.notification.service.NotificationMessage;
import com.example.own.notification.service.NotificationSender;
import com.example.own.support.ClubRows;
import com.example.own.support.UserRows;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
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

/** 클럽 알림마다 받는 사람과 내용 (PRD v2 BR-108, contracts/api/05-mypage-notification.md, 09-club.md). */
@SpringBootTest
@Transactional
class ClubNotificationTest {

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    JwtTokenProvider tokenProvider;

    @MockitoBean
    EventPublisher events;

    @MockitoBean
    NotificationSender notifications;

    MockMvc mvc;
    long leader;
    long staff;
    long member;
    long applicant;
    long club;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        leader = UserRows.insert(jdbc, "클럽장");
        staff = UserRows.insert(jdbc, "운영진");
        member = UserRows.insert(jdbc, "멤버");
        applicant = UserRows.insert(jdbc, "스매시");
        club = ClubRows.insert(jdbc, "북구셔틀콕", leader, 10, ClubJoinType.APPROVAL);
        ClubRows.addMember(jdbc, club, staff, ClubRole.STAFF);
        ClubRows.addMember(jdbc, club, member, ClubRole.MEMBER);
    }

    @Test
    void 가입_신청은_클럽장과_운영진이_받고_다시_신청해도_또_가지_않는다() throws Exception {
        apply().andExpect(status().isCreated());
        apply();

        assertThat(sent()).extracting(NotificationMessage::userId).containsExactlyInAnyOrder(leader, staff);
        assertThat(sent()).allSatisfy(message -> {
            assertThat(message.type()).isEqualTo(NotificationType.CLUB_JOIN_REQUESTED);
            assertThat(message.clubId()).isEqualTo(club);
            assertThat(message.body()).isEqualTo("스매시님이 북구셔틀콕 가입을 신청했어요.");
        });
    }

    @Test
    void 바로_가입하면_알림이_없다() throws Exception {
        apply();
        Mockito.clearInvocations(notifications);
        jdbc.update("update clubs set join_type = 'INSTANT' where id = ?", club);

        // 대기 중이던 신청이 같이 끝나도 승인 알림은 보내지 않는다 (09-club.md)
        apply();

        assertThat(sent()).isEmpty();
    }

    @Test
    void 승인하면_신청한_사람만_받는다() throws Exception {
        long requestId = requestId();

        as(staff, post("/v1/clubs/{id}/join-requests/{requestId}/approve", club, requestId))
                .andExpect(status().isOk());

        assertSentOnly(applicant, NotificationType.CLUB_JOIN_APPROVED, "북구셔틀콕 멤버가 됐어요.");
    }

    @Test
    void 거절하면_신청한_사람만_받는다() throws Exception {
        long requestId = requestId();

        as(staff, post("/v1/clubs/{id}/join-requests/{requestId}/reject", club, requestId))
                .andExpect(status().isOk());
        // 이미 처리한 신청은 또 알리지 않는다
        as(leader, post("/v1/clubs/{id}/join-requests/{requestId}/reject", club, requestId))
                .andExpect(status().isConflict());

        assertSentOnly(applicant, NotificationType.CLUB_JOIN_REJECTED, "북구셔틀콕 가입 신청이 거절됐어요. 다시 신청할 수 있어요.");
    }

    @Test
    void 강퇴하면_강퇴된_사람만_받는다() throws Exception {
        as(staff, delete("/v1/clubs/{id}/members/{userId}", club, member)).andExpect(status().isNoContent());

        assertSentOnly(member, NotificationType.CLUB_KICKED, "북구셔틀콕에서 강퇴됐어요.");
    }

    @Test
    void 운영진_지정과_해제는_본인이_받고_역할이_그대로면_알리지_않는다() throws Exception {
        for (int i = 0; i < 2; i++) {
            as(leader, put("/v1/clubs/{id}/staff/{userId}", club, member)).andExpect(status().isOk());
        }
        assertSentOnly(member, NotificationType.CLUB_ROLE_CHANGED, "북구셔틀콕의 운영진이 됐어요.");

        Mockito.clearInvocations(notifications);
        for (int i = 0; i < 2; i++) {
            as(leader, delete("/v1/clubs/{id}/staff/{userId}", club, member)).andExpect(status().isOk());
        }
        assertSentOnly(member, NotificationType.CLUB_ROLE_CHANGED, "북구셔틀콕의 운영진에서 해제됐어요.");
    }

    @Test
    void 클럽장을_넘기면_새_클럽장만_받는다() throws Exception {
        as(leader, put("/v1/clubs/{id}/leader", club).contentType(MediaType.APPLICATION_JSON)
                .content("{\"userId\":" + staff + "}")).andExpect(status().isOk());

        assertSentOnly(staff, NotificationType.CLUB_ROLE_CHANGED, "북구셔틀콕의 클럽장이 됐어요.");
    }

    private void assertSentOnly(long receiver, NotificationType type, String body) {
        assertThat(sent()).singleElement().satisfies(message -> {
            assertThat(message.userId()).isEqualTo(receiver);
            assertThat(message.type()).isEqualTo(type);
            assertThat(message.clubId()).isEqualTo(club);
            assertThat(message.body()).isEqualTo(body);
        });
    }

    private ResultActions apply() throws Exception {
        return as(applicant, post("/v1/clubs/{id}/members", club));
    }

    /** 신청을 하나 만든다. 클럽장과 운영진에게 간 신청 알림은 지운다. */
    private long requestId() throws Exception {
        String body = apply().andReturn().getResponse().getContentAsString();
        Mockito.clearInvocations(notifications);
        return ((Number) JsonPath.read(body, "$.joinRequest.requestId")).longValue();
    }

    private List<NotificationMessage> sent() {
        return Mockito.mockingDetails(notifications).getInvocations().stream()
                .map(call -> (NotificationMessage) call.getArgument(0)).toList();
    }

    private ResultActions as(long userId, MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.header("Authorization", "Bearer " + tokenProvider.issueAccess(userId).value()));
    }
}
