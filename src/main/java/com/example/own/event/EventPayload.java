package com.example.own.event;

import java.util.List;

/**
 * 이벤트별 payload. 필드 이름은 contracts/api/07-server-to-server.md 그대로다.
 * 이벤트를 보내려면 이 중 하나를 만들어 {@link EventPublisher#publish}에 넘긴다.
 */
public sealed interface EventPayload {

    EventType type();

    record PostCreated(long postId, long authorId) implements EventPayload {
        @Override
        public EventType type() {
            return EventType.POST_CREATED;
        }
    }

    record PostDeleted(long postId) implements EventPayload {
        @Override
        public EventType type() {
            return EventType.POST_DELETED;
        }
    }

    record PostCancelled(long postId) implements EventPayload {
        @Override
        public EventType type() {
            return EventType.POST_CANCELLED;
        }
    }

    record PostEnded(long postId) implements EventPayload {
        @Override
        public EventType type() {
            return EventType.POST_ENDED;
        }
    }

    record ParticipationConfirmed(long postId, long userId) implements EventPayload {
        @Override
        public EventType type() {
            return EventType.PARTICIPATION_CONFIRMED;
        }
    }

    /** reason은 USER_CANCELLED, WITHDRAWN, KICKED */
    record ParticipationCancelled(long postId, long userId, CancelReason reason) implements EventPayload {
        @Override
        public EventType type() {
            return EventType.PARTICIPATION_CANCELLED;
        }
    }

    record ClubCreated(long clubId, long leaderId) implements EventPayload {
        @Override
        public EventType type() {
            return EventType.CLUB_CREATED;
        }
    }

    record ClubJoined(long clubId, long userId) implements EventPayload {
        @Override
        public EventType type() {
            return EventType.CLUB_JOINED;
        }
    }

    /** reason은 LEFT(스스로 나감) 또는 KICKED(강퇴) */
    record ClubLeft(long clubId, long userId, LeaveReason reason) implements EventPayload {
        @Override
        public EventType type() {
            return EventType.CLUB_LEFT;
        }
    }

    record ClubDisbanded(long clubId) implements EventPayload {
        @Override
        public EventType type() {
            return EventType.CLUB_DISBANDED;
        }
    }

    /** memberIds는 두 클럽의 클럽장과 운영진이다 (PRD v2 BR-52) */
    record AllianceCreated(long allianceId, List<Long> clubIds, List<Long> memberIds) implements EventPayload {
        @Override
        public EventType type() {
            return EventType.ALLIANCE_CREATED;
        }
    }

    record AllianceJoined(long allianceId, long userId) implements EventPayload {
        @Override
        public EventType type() {
            return EventType.ALLIANCE_JOINED;
        }
    }

    record AllianceLeft(long allianceId, long userId) implements EventPayload {
        @Override
        public EventType type() {
            return EventType.ALLIANCE_LEFT;
        }
    }

    record AllianceEnded(long allianceId) implements EventPayload {
        @Override
        public EventType type() {
            return EventType.ALLIANCE_ENDED;
        }
    }

    /** 타임아웃이 생기거나 클럽장이 풀었을 때 (PRD v2 BR-80, BR-82) */
    record UserTimeoutChanged(long userId) implements EventPayload {
        @Override
        public EventType type() {
            return EventType.USER_TIMEOUT_CHANGED;
        }
    }

    record UserBlocked(long blockerId, long blockedId) implements EventPayload {
        @Override
        public EventType type() {
            return EventType.USER_BLOCKED;
        }
    }

    record UserUnblocked(long blockerId, long blockedId) implements EventPayload {
        @Override
        public EventType type() {
            return EventType.USER_UNBLOCKED;
        }
    }

    /** MVP 이후 */
    record UserWithdrawn(long userId) implements EventPayload {
        @Override
        public EventType type() {
            return EventType.USER_WITHDRAWN;
        }
    }

    enum CancelReason {
        USER_CANCELLED,
        WITHDRAWN,
        /** 클럽에서 강퇴돼 확정 참가가 자동 취소됐다 (PRD v2 BR-46) */
        KICKED
    }

    enum LeaveReason {
        LEFT,
        KICKED
    }
}
