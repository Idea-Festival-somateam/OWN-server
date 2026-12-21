package com.example.own.post.domain;

import com.example.own.global.error.ErrorCode;
import com.example.own.global.error.ErrorResponse.Detail;
import java.util.List;

/** 참가 신청이 막히는 이유. code는 참가 신청 에러 코드이고, 조건 미충족이면 details에 어느 조건인지 담는다. */
public record JoinBlock(ErrorCode code, List<Detail> details) {

    public JoinBlock(ErrorCode code) {
        this(code, List.of());
    }
}
