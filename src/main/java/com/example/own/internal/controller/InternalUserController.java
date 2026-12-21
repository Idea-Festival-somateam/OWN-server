package com.example.own.internal.controller;

import com.example.own.internal.dto.UserSummariesRequest;
import com.example.own.internal.dto.UserSummaryResponse;
import com.example.own.internal.service.InternalUserService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Nest 전용 내부 API (contracts/api/07-server-to-server.md). X-Internal-Token으로만 부른다. */
@RestController
public class InternalUserController {

    private final InternalUserService internalUserService;

    public InternalUserController(InternalUserService internalUserService) {
        this.internalUserService = internalUserService;
    }

    /** 여러 명을 한 번에. 요청한 순서대로 주고, 없는 사용자는 뺀다 */
    @PostMapping("/internal/v1/users/summaries")
    public List<UserSummaryResponse> summaries(@Valid @RequestBody UserSummariesRequest request) {
        return internalUserService.summaries(request.userIds());
    }
}
