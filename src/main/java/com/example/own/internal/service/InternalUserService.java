package com.example.own.internal.service;

import com.example.own.internal.dto.UserSummaryResponse;
import com.example.own.user.domain.User;
import com.example.own.user.repository.UserRepository;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Nest가 메시지에 보낸 사람 정보를 붙일 때 쓰는 사용자 요약 (PRD 10.2, contracts/api/07-server-to-server.md). */
@Service
public class InternalUserService {

    private final UserRepository userRepository;

    public InternalUserService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    /**
     * 요청한 순서대로, 같은 ID는 한 번만 준다. 없는 사용자는 결과에서 뺀다 (계약에 없는 제안 동작이라 확인이 필요하다).
     * 항상 DB의 최신 값으로 만든다.
     */
    @Transactional(readOnly = true)
    public List<UserSummaryResponse> summaries(List<Long> userIds) {
        LinkedHashSet<Long> ids = new LinkedHashSet<>(userIds);
        if (ids.isEmpty()) {
            return List.of();
        }
        Map<Long, User> users = userRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
        return ids.stream()
                .map(users::get)
                .filter(Objects::nonNull)
                .map(UserSummaryResponse::from)
                .toList();
    }
}
