package com.example.own.block.controller;

import com.example.own.block.dto.BlockRequest;
import com.example.own.block.dto.BlockResponse;
import com.example.own.block.service.BlockService;
import com.example.own.global.paging.CursorResponse;
import com.example.own.global.paging.IdCursor;
import com.example.own.global.security.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 차단 (contracts/api/05-mypage-notification.md). 모두 회원만. */
@RestController
public class BlockController {

    private final BlockService blockService;

    public BlockController(BlockService blockService) {
        this.blockService = blockService;
    }

    /** 이미 차단했어도 201과 처음 차단한 결과 */
    @PostMapping("/v1/blocks")
    @ResponseStatus(HttpStatus.CREATED)
    public BlockResponse block(@CurrentUser Long userId, @Valid @RequestBody BlockRequest request) {
        return blockService.block(userId, request.userId());
    }

    @GetMapping("/v1/blocks")
    public CursorResponse<BlockResponse> list(
            @CurrentUser Long userId,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "" + IdCursor.DEFAULT_SIZE) @Min(1) @Max(IdCursor.MAX_SIZE) int size) {
        return blockService.list(userId, cursor, size);
    }

    /** 차단하지 않은 상대여도 204 */
    @DeleteMapping("/v1/blocks/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unblock(@CurrentUser Long userId, @PathVariable("userId") long targetId) {
        blockService.unblock(userId, targetId);
    }
}
