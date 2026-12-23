package com.example.own.club.service;

import com.example.own.club.dto.ClubDetailResponse;
import com.example.own.club.repository.ClubRepository;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 클럽 정보 보기 (PRD v2 BR-48). 비회원도 볼 수 있다. */
@Service
public class ClubQueryService {

    private final ClubRepository clubs;
    private final ClubDetailAssembler assembler;

    ClubQueryService(ClubRepository clubs, ClubDetailAssembler assembler) {
        this.clubs = clubs;
        this.assembler = assembler;
    }

    /** @param viewerId 보는 사람. 로그인하지 않았으면 null */
    @Transactional(readOnly = true)
    public ClubDetailResponse detail(long clubId, Long viewerId) {
        return clubs.findById(clubId)
                .map(club -> assembler.assemble(club, viewerId))
                .orElseThrow(() -> new BusinessException(ErrorCode.CLUB_NOT_FOUND));
    }
}
