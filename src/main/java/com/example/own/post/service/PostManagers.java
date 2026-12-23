package com.example.own.post.service;

import com.example.own.club.domain.ClubRole;
import com.example.own.club.service.ClubPostAccess;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.post.domain.Post;
import org.springframework.stereotype.Component;

/**
 * 모집글을 수정·일정 변경·삭제·취소할 수 있는 사람. 개인 모집글은 작성자만이다.
 * 클럽 모집글은 클럽장과, 지금도 운영진인 작성자다 (PRD v2 BR-113). 다른 운영진은 할 수 없고,
 * 작성자가 클럽을 나가거나 강퇴되거나 운영진에서 해제되면 권한이 없어진다.
 * 해체한 클럽의 글(끝났거나 취소된 것만 남는다)은 작성자가 관리한다.
 */
@Component
class PostManagers {

    private final ClubPostAccess clubs;

    PostManagers(ClubPostAccess clubs) {
        this.clubs = clubs;
    }

    /** @throws BusinessException NOT_POST_AUTHOR */
    void require(Post post, long userId) {
        boolean author = post.getAuthorId() == userId;
        boolean allowed = author;
        if (post.getClubId() != null && clubs.exists(post.getClubId())) {
            ClubRole role = clubs.roleOf(post.getClubId(), userId).orElse(null);
            allowed = role == ClubRole.LEADER || (author && role == ClubRole.STAFF);
        }
        if (!allowed) {
            throw new BusinessException(ErrorCode.NOT_POST_AUTHOR);
        }
    }
}
