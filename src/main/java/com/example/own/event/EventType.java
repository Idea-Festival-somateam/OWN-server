package com.example.own.event;

/**
 * Redis 이벤트 종류. type 문자열은 contracts/api/07-server-to-server.md 그대로다.
 */
public enum EventType {

    POST_CREATED("post.created"),
    POST_DELETED("post.deleted"),
    POST_CANCELLED("post.cancelled"),
    POST_ENDED("post.ended"),
    PARTICIPATION_CONFIRMED("participation.confirmed"),
    PARTICIPATION_CANCELLED("participation.cancelled"),
    CLUB_CREATED("club.created"),
    CLUB_JOINED("club.joined"),
    CLUB_LEFT("club.left"),
    CLUB_DISBANDED("club.disbanded"),
    ALLIANCE_CREATED("alliance.created"),
    ALLIANCE_JOINED("alliance.joined"),
    ALLIANCE_LEFT("alliance.left"),
    ALLIANCE_ENDED("alliance.ended"),
    USER_TIMEOUT_CHANGED("user.timeout-changed"),
    USER_BLOCKED("user.blocked"),
    USER_UNBLOCKED("user.unblocked"),
    /** MVP 이후 */
    USER_WITHDRAWN("user.withdrawn");

    private final String value;

    EventType(String value) {
        this.value = value;
    }

    public String value() {
        return value;
    }
}
