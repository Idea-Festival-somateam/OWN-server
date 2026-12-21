package com.example.own.block.service;

import com.example.own.block.repository.BlockRepository;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 다른 도메인이 쓰는 차단 관계 확인 (PRD BR-25). 차단은 방향이 있지만, 숨기기·참가 막기·팔로우 막기는
 * 어느 쪽이 차단했든 똑같이 적용하므로 여기 메서드는 모두 '어느 쪽으로든 차단 관계인가'를 본다.
 *
 * <p>쓰는 곳 예: 참가 신청(상대가 만든 모임에 참가 불가), 모집글 목록·추천(서로의 글 숨김), 팔로우·메시지 요청(차단 중 불가).
 */
@Component
@Transactional(readOnly = true)
public class BlockQuery {

    /** IN 목록 하나에 넣는 최대 개수. 넘으면 나눠서 조회한다. */
    static final int CHUNK_SIZE = 1000;

    private final BlockRepository blockRepository;

    public BlockQuery(BlockRepository blockRepository) {
        this.blockRepository = blockRepository;
    }

    /** 두 사람 사이에 어느 쪽으로든 차단이 있으면 true. 같은 사람이면 false. */
    public boolean isBlockedBetween(long userId, long otherId) {
        if (userId == otherId) {
            return false;
        }
        return blockRepository.existsBetween(userId, otherId);
    }

    /**
     * otherIds 가운데 userId와 어느 쪽으로든 차단 관계인 사람만 돌려준다. 이미 가져온 목록을 거를 때 쓴다.
     * null과 userId 자신은 무시한다. 결과의 순서는 정해져 있지 않다.
     */
    public Set<Long> blockedAmong(long userId, Collection<Long> otherIds) {
        Set<Long> candidates = new LinkedHashSet<>();
        for (Long id : otherIds) {
            if (id != null && id != userId) {
                candidates.add(id);
            }
        }
        Set<Long> blocked = new HashSet<>();
        List<Long> all = new ArrayList<>(candidates);
        for (int from = 0; from < all.size(); from += CHUNK_SIZE) {
            List<Long> chunk = all.subList(from, Math.min(from + CHUNK_SIZE, all.size()));
            blocked.addAll(blockRepository.findBlockedIn(userId, chunk));
            blocked.addAll(blockRepository.findBlockersIn(userId, chunk));
        }
        return blocked;
    }

    /**
     * userId와 어느 쪽으로든 차단 관계인 사람 전부. 목록 쿼리에서 처음부터 빼야 할 때 쓴다
     * (예: 작성자가 이 안에 있는 모집글을 WHERE에서 제외. 읽은 뒤 거르면 페이지 크기가 어긋난다).
     */
    public Set<Long> relatedUserIds(long userId) {
        Set<Long> related = new HashSet<>(blockRepository.findBlockedIds(userId));
        related.addAll(blockRepository.findBlockerIds(userId));
        return related;
    }
}
