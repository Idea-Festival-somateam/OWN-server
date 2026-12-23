package com.example.own.promotion.domain;

import com.example.own.post.domain.JoinScope;
import com.example.own.post.domain.Post;
import com.example.own.user.domain.Sport;

/** 홍보 대상 (PRD v2 BR-88, contracts/api/12-promotion.md). 선언 순서가 응답의 audiences 순서다. */
public enum PromotionAudience {
    /** 같은 종목의 다른 클럽. 클럽장과 운영진이 받는다 */
    SIMILAR_CLUBS,
    /** 활동 지역과 관심 종목이 맞는 개인 */
    MATCHING_USERS,
    /** 그 클럽 멤버 중 아직 참가하지 않은 사람 */
    CLUB_MEMBERS,
    /** 보내는 사람의 팔로워 */
    FOLLOWERS;

    /** 이 글에서 고를 수 있는 대상인지. '멤버만' 글은 클럽 밖으로 홍보하지 않는다 (BR-30). 모집 중인지는 보지 않는다. */
    public boolean allowedFor(Post post) {
        boolean openToAnyone = post.getClubId() == null || post.getJoinScope() == JoinScope.ANYONE;
        return switch (this) {
            case SIMILAR_CLUBS, MATCHING_USERS -> openToAnyone && post.getSport() != Sport.OTHER;
            case CLUB_MEMBERS -> post.getClubId() != null;
            case FOLLOWERS -> openToAnyone;
        };
    }
}
