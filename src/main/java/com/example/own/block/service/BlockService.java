package com.example.own.block.service;

import com.example.own.block.domain.Block;
import com.example.own.block.dto.BlockResponse;
import com.example.own.block.repository.BlockRepository;
import com.example.own.event.EventPayload;
import com.example.own.event.EventPublisher;
import com.example.own.follow.service.FollowService;
import com.example.own.global.config.ClockConfig;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.global.paging.CursorResponse;
import com.example.own.global.paging.IdCursor;
import com.example.own.global.persistence.DeadlockRetry;
import com.example.own.user.domain.User;
import com.example.own.user.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 차단하기, 차단 목록, 차단 해제 (PRD FR-SAFE-02, BR-25, contracts/api/05-mypage-notification.md).
 * 차단하면 서로의 팔로우를 끊는다.
 *
 * <p>Nest가 1:1 방을 막고 여는 데 쓰는 이벤트를 보낸다 (contracts/api/07-server-to-server.md):
 * <ul>
 *   <li>user.blocked: 차단이 새로 저장될 때만. 저장과 같은 트랜잭션에서 Outbox에 넣어서, 차단이 저장되지 않으면 이벤트도 없다.
 *       이미 차단돼 있었으면 보내지 않는다.</li>
 *   <li>user.unblocked: 차단이 실제로 지워질 때만. 차단하지 않은 상대를 해제하면(204) 보내지 않는다.</li>
 * </ul>
 * 모집글·추천 숨김, 참가 막기는 각 기능에서 {@link BlockQuery}로 차단 관계를 읽어 처리한다.
 */
@Service
public class BlockService {

    private final BlockRepository blockRepository;
    private final UserRepository userRepository;
    private final FollowService followService;
    private final EventPublisher eventPublisher;
    private final TransactionTemplate tx;
    private final Clock clock;

    public BlockService(BlockRepository blockRepository, UserRepository userRepository, FollowService followService,
                        EventPublisher eventPublisher, PlatformTransactionManager txManager, Clock clock) {
        this.blockRepository = blockRepository;
        this.userRepository = userRepository;
        this.followService = followService;
        this.eventPublisher = eventPublisher;
        this.tx = new TransactionTemplate(txManager);
        this.clock = clock;
    }

    /**
     * 차단한다. 이미 차단했으면 처음 차단한 결과를 그대로 돌려준다.
     *
     * <p>메서드 전체에는 트랜잭션을 걸지 않았다. 같은 차단 요청 둘이 동시에 오면 하나는 유니크 제약에 걸리는데, 실패한 저장의
     * 트랜잭션은 되돌릴 수밖에 없어서 같은 트랜잭션 안에서는 이미 있는 차단을 다시 읽을 수 없다. 그래서 저장(과 이벤트)은
     * 짧은 트랜잭션으로 끝내고, 실패하면 새로 읽는다.
     * 그래서 다른 트랜잭션 안에서 부르지 않는다. 바깥 트랜잭션에 합류한 채 유니크 제약에 걸리면 바깥이 rollback-only가 되어
     * 커밋할 때 UnexpectedRollbackException이 난다.
     *
     * @param blockerId Access 토큰의 사용자 ID
     * @param targetId  차단할 사람
     * @throws BusinessException CANNOT_BLOCK_SELF: 자기 자신. USER_NOT_FOUND: 상대가 없거나 토큰의 회원이 DB에 없을 때
     */
    public BlockResponse block(long blockerId, long targetId) {
        if (blockerId == targetId) {
            throw new BusinessException(ErrorCode.CANNOT_BLOCK_SELF);
        }
        User target = userRepository.findById(targetId)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        User blocker = userRepository.findById(blockerId)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        BlockResponse response = saveOrGetExisting(blocker, target);
        // 차단을 저장(커밋)한 다음에 끊어야 동시에 들어온 팔로우가 남지 않는다. 이미 차단돼 있었어도 다시 끊는다
        // (지난번에 팔로우를 끊다 실패했으면 이번에 마저 끊긴다)
        followService.cutBetween(blockerId, targetId);
        return response;
    }

    private BlockResponse saveOrGetExisting(User blocker, User target) {
        long blockerId = blocker.getId();
        long targetId = target.getId();
        var existing = blockRepository.findWithBlocked(blockerId, targetId);
        if (existing.isPresent()) {
            return BlockResponse.from(existing.get());
        }
        Instant now = clock.instant().truncatedTo(ChronoUnit.SECONDS);
        try {
            // 차단 저장과 user.blocked(Outbox)를 한 트랜잭션으로. 유니크 제약에 걸리면 둘 다 되돌아간다
            Block saved = DeadlockRetry.run(() -> tx.execute(status -> {
                Block block = blockRepository.saveAndFlush(new Block(blocker, target, now));
                eventPublisher.publish(new EventPayload.UserBlocked(blockerId, targetId));
                return block;
            }));
            return new BlockResponse(target.getId(), target.getNickname(), target.getProfileImageUrl(),
                    ClockConfig.toSeoul(saved.getBlockedAt()));
        } catch (DataIntegrityViolationException e) {
            // 그 사이 같은 차단이 먼저 저장됐다. 이벤트는 먼저 저장한 요청이 보냈다
            return blockRepository.findWithBlocked(blockerId, targetId)
                    .map(BlockResponse::from)
                    .orElseThrow(() -> e);
        }
    }

    /**
     * 내가 차단한 사람을 최근에 차단한 순으로.
     *
     * @throws BusinessException INVALID_REQUEST: 서버가 만든 커서가 아닐 때
     */
    @Transactional(readOnly = true)
    public CursorResponse<BlockResponse> list(long blockerId, String cursor, int size) {
        Long beforeId = IdCursor.decode(cursor);
        List<Block> rows = blockRepository.findPage(blockerId, beforeId, Limit.of(size + 1));
        boolean hasNext = rows.size() > size;
        List<Block> page = hasNext ? rows.subList(0, size) : rows;
        String nextCursor = hasNext ? IdCursor.encode(page.getLast().getId()) : null;
        return new CursorResponse<>(page.stream().map(BlockResponse::from).toList(), nextCursor, hasNext);
    }

    /**
     * 차단을 푼다. 차단하지 않은 상대(없는 사용자, 자기 자신 포함)여도 아무 일 없이 끝난다.
     * 실제로 지운 차단이 있을 때만 user.unblocked를 보낸다. 같은 해제가 동시에 와도 지우는 요청은 하나라 이벤트도 하나다.
     */
    public void unblock(long blockerId, long targetId) {
        DeadlockRetry.run(() -> tx.execute(status -> {
            int deleted = blockRepository.deleteBlock(blockerId, targetId);
            if (deleted > 0) {
                eventPublisher.publish(new EventPayload.UserUnblocked(blockerId, targetId));
            }
            return deleted;
        }));
    }
}
