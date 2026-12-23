package com.example.own.moderation.service;

import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.global.persistence.DeadlockRetry;
import com.example.own.moderation.domain.ModeratedMessage;
import com.example.own.moderation.domain.ModerationCategory;
import com.example.own.moderation.dto.ChatModerationRequest;
import com.example.own.moderation.dto.ChatModerationRequest.Message;
import com.example.own.moderation.dto.ChatModerationResponse;
import com.example.own.moderation.repository.ModeratedMessageRepository;
import com.example.own.moderation.service.StrikeRecorder.CheckedMessage;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Nest가 넘긴 단체 채팅 메시지 검사 (PRD v2 BR-77, contracts/api/07-server-to-server.md).
 * AI를 부르는 동안 DB를 잡지 않게 트랜잭션 없이 부르고, 결과는 StrikeRecorder가 한 트랜잭션으로 저장한다.
 * 메시지 원문은 로그에 남기지 않는다.
 */
@Service
public class ChatModerationService {

    private static final Logger log = LoggerFactory.getLogger(ChatModerationService.class);

    private final ContentModerator moderator;
    private final ModeratedMessageRepository messages;
    private final StrikeRecorder recorder;

    ChatModerationService(ContentModerator moderator, ModeratedMessageRepository messages, StrikeRecorder recorder) {
        this.moderator = moderator;
        this.messages = messages;
        this.recorder = recorder;
    }

    /** @throws BusinessException MODERATION_UNAVAILABLE: AI가 답하지 않음. 하나도 처리하지 않은 것이다 */
    public ChatModerationResponse moderate(ChatModerationRequest request) {
        Map<Long, Message> requested = new LinkedHashMap<>();
        request.messages().forEach(message -> requested.putIfAbsent(message.messageId(), message));
        Map<Long, List<ModerationCategory>> results = new HashMap<>();
        messages.findAllById(requested.keySet())
                .forEach((ModeratedMessage done) -> results.put(done.getId(), done.getCategories()));
        List<Message> fresh = requested.values().stream()
                .filter(message -> !results.containsKey(message.messageId()))
                .toList();
        if (!fresh.isEmpty()) {
            List<CheckedMessage> checked = inspect(fresh);
            // 홍보도 회원 행을 여러 개 잠근다. 교착으로 되돌려지면 저장만 다시 하고 AI는 다시 부르지 않는다
            results.putAll(DeadlockRetry.run(() -> recorder.recordMessages(checked)));
        }
        return new ChatModerationResponse(request.messages().stream()
                .map(message -> ChatModerationResponse.Result.of(message.messageId(), results.get(message.messageId())))
                .toList());
    }

    private List<CheckedMessage> inspect(List<Message> fresh) {
        List<List<ModerationCategory>> found = moderator.inspect(fresh.stream().map(Message::content).toList());
        if (found.size() != fresh.size()) {
            // 어느 메시지의 결과인지 알 수 없다. 엉뚱한 사람의 횟수를 올리지 않게 통째로 버린다
            log.warn("AI 검사 결과의 개수가 다르다: 메시지 {}개, 결과 {}개", fresh.size(), found.size());
            throw new BusinessException(ErrorCode.MODERATION_UNAVAILABLE);
        }
        List<CheckedMessage> checked = new ArrayList<>();
        for (int i = 0; i < fresh.size(); i++) {
            Message message = fresh.get(i);
            checked.add(new CheckedMessage(message.messageId(), message.userId(), message.content(),
                    message.createdAt().toInstant(), found.get(i)));
        }
        return checked;
    }
}
