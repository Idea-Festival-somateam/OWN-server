package com.example.own.club.service;

import com.example.own.club.domain.Club;
import com.example.own.club.domain.ClubNames;
import com.example.own.club.domain.ClubPolicy;
import com.example.own.club.dto.ClubDetailResponse;
import com.example.own.club.dto.ClubUpdateRequest;
import com.example.own.club.repository.ClubMemberRepository;
import com.example.own.club.repository.ClubRepository;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 클럽 정보 수정 (PRD v2 BR-43). 클럽장과 운영진만 이름, 지역, 소개, 사진, 정원, 가입 방식을 바꾼다. */
@Service
public class ClubEditService {

    private final ClubRepository clubs;
    private final ClubMemberRepository members;
    private final ClubImageUrls clubImageUrls;
    private final ClubDetailAssembler assembler;

    ClubEditService(ClubRepository clubs, ClubMemberRepository members, ClubImageUrls clubImageUrls,
                    ClubDetailAssembler assembler) {
        this.clubs = clubs;
        this.members = members;
        this.clubImageUrls = clubImageUrls;
        this.assembler = assembler;
    }

    /** @param userId 인증 토큰에서 꺼낸 사용자 ID */
    @Transactional
    public ClubDetailResponse edit(long clubId, long userId, ClubUpdateRequest request) {
        // 정원을 줄이는 순간에 가입이 들어와도 인원이 정원을 넘지 않게 클럽 행을 먼저 잠근다 (BR-33)
        Club club = clubs.findByIdForUpdate(clubId)
                .orElseThrow(() -> new BusinessException(ErrorCode.CLUB_NOT_FOUND));
        boolean allowed = members.findByClubIdAndUserId(clubId, userId)
                .filter(member -> member.getRole().isStaffOrLeader())
                .isPresent();
        if (!allowed) {
            throw new BusinessException(ErrorCode.NOT_CLUB_STAFF);
        }

        // 하나라도 규칙에 어긋나면 아무것도 바꾸지 않는다
        String name = request.name() == null ? null : ClubPolicy.validateName(request.name());
        if (request.capacity() != null) {
            ClubPolicy.validateCapacityChange(request.capacity(), club.getMemberCount());
        }
        String imageUrl = request.imageUrl();
        // 다른 운영진이 올린 지금 사진을 그대로 다시 보낸 것은 바꾸는 것이 아니라서 받는다
        if (imageUrl != null && !imageUrl.isEmpty() && !imageUrl.equals(club.getImageUrl())) {
            clubImageUrls.validate(userId, imageUrl);
        }
        if (name != null) {
            String newKey = ClubNames.key(name);
            // 지금 이름과 같거나 대소문자·띄어쓰기만 다르면 중복이 아니다
            if (!newKey.equals(club.getNameKey()) && clubs.existsByNameKey(newKey)) {
                throw new BusinessException(ErrorCode.CLUB_NAME_DUPLICATED);
            }
        }

        if (name != null) {
            club.rename(name);
        }
        if (request.region() != null) {
            club.changeRegion(request.region());
        }
        if (request.description() != null) {
            club.changeDescription(request.description().isEmpty() ? null : request.description());
        }
        if (imageUrl != null) {
            club.changeImage(imageUrl.isEmpty() ? null : imageUrl);
        }
        if (request.capacity() != null) {
            club.changeCapacity(request.capacity());
        }
        if (request.joinType() != null) {
            club.changeJoinType(request.joinType());
        }

        try {
            // 같은 이름으로 동시에 바꾸면 위 확인을 둘 다 통과한다. 그때는 DB 유니크 제약이 하나만 남긴다.
            clubs.flush();
        } catch (DataIntegrityViolationException e) {
            throw ClubDuplicates.translate(e);
        }
        return assembler.assemble(club, userId);
    }
}
