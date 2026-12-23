package com.example.own.event;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Nest가 읽는 JSON 모양이 계약(07-server-to-server.md)과 같은지 본다.
 */
@SpringBootTest
class OwnEventJsonTest {

    @Autowired
    JsonMapper jsonMapper;

    private static final UUID EVENT_ID = UUID.fromString("0f8c7a5e-3b1d-4f0a-9a6e-7c2d1b4e5f60");
    private static final OffsetDateTime OCCURRED_AT = OffsetDateTime.of(2026, 12, 12, 20, 0, 0, 0, ZoneOffset.ofHours(9));

    private JsonNode json(EventPayload payload) {
        OwnEvent event = new OwnEvent(EVENT_ID, payload.type().value(), 1, OCCURRED_AT, payload);
        return jsonMapper.readTree(jsonMapper.writeValueAsString(event));
    }

    @Test
    void 공통_형식을_계약대로_만든다() {
        JsonNode json = json(new EventPayload.ParticipationCancelled(42, 12, EventPayload.CancelReason.USER_CANCELLED));

        assertThat(json.propertyNames()).containsExactlyInAnyOrder("eventId", "type", "version", "occurredAt", "payload");
        assertThat(json.get("eventId").asString()).isEqualTo("0f8c7a5e-3b1d-4f0a-9a6e-7c2d1b4e5f60");
        assertThat(json.get("type").asString()).isEqualTo("participation.cancelled");
        assertThat(json.get("version").asInt()).isEqualTo(1);
        assertThat(json.get("occurredAt").asString()).isEqualTo("2026-12-12T20:00:00+09:00");
        assertThat(json.get("payload").propertyNames()).containsExactlyInAnyOrder("postId", "userId", "reason");
        assertThat(json.get("payload").get("postId").asLong()).isEqualTo(42);
        assertThat(json.get("payload").get("userId").asLong()).isEqualTo(12);
        assertThat(json.get("payload").get("reason").asString()).isEqualTo("USER_CANCELLED");
    }

    @Test
    void payload의_type은_JSON에_나가지_않는다() {
        JsonNode payload = json(new EventPayload.PostCreated(42, 7)).get("payload");

        assertThat(payload.propertyNames()).containsExactlyInAnyOrder("postId", "authorId");
    }

    @Test
    void 이벤트_종류마다_계약의_type과_필드를_쓴다() {
        assertPayload(new EventPayload.PostCreated(1, 2), "post.created", "postId", "authorId");
        assertPayload(new EventPayload.PostDeleted(1), "post.deleted", "postId");
        assertPayload(new EventPayload.PostCancelled(1), "post.cancelled", "postId");
        assertPayload(new EventPayload.PostEnded(1), "post.ended", "postId");
        assertPayload(new EventPayload.ParticipationConfirmed(1, 2), "participation.confirmed", "postId", "userId");
        assertPayload(new EventPayload.ParticipationCancelled(1, 2, EventPayload.CancelReason.WITHDRAWN),
                "participation.cancelled", "postId", "userId", "reason");
        assertPayload(new EventPayload.ClubCreated(1, 2), "club.created", "clubId", "leaderId");
        assertPayload(new EventPayload.ClubJoined(1, 2), "club.joined", "clubId", "userId");
        assertPayload(new EventPayload.ClubDisbanded(1), "club.disbanded", "clubId");
        assertPayload(new EventPayload.ClubLeft(1, 2, EventPayload.LeaveReason.KICKED), "club.left", "clubId", "userId",
                "reason");
        assertPayload(new EventPayload.AllianceCreated(1, java.util.List.of(2L, 3L), java.util.List.of(4L)),
                "alliance.created", "allianceId", "clubIds", "memberIds");
        assertPayload(new EventPayload.AllianceJoined(1, 2), "alliance.joined", "allianceId", "userId");
        assertPayload(new EventPayload.AllianceLeft(1, 2), "alliance.left", "allianceId", "userId");
        assertPayload(new EventPayload.AllianceEnded(1), "alliance.ended", "allianceId");
        assertPayload(new EventPayload.UserBlocked(1, 2), "user.blocked", "blockerId", "blockedId");
        assertPayload(new EventPayload.UserUnblocked(1, 2), "user.unblocked", "blockerId", "blockedId");
        assertPayload(new EventPayload.UserWithdrawn(1), "user.withdrawn", "userId");
    }

    private void assertPayload(EventPayload payload, String type, String... fields) {
        JsonNode json = json(payload);
        assertThat(json.get("type").asString()).isEqualTo(type);
        assertThat(json.get("payload").propertyNames()).containsExactlyInAnyOrder(fields);
    }
}
