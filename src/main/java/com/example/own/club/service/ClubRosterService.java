package com.example.own.club.service;

import com.example.own.club.domain.ClubKickedMember;
import com.example.own.club.domain.ClubMember;
import com.example.own.club.dto.ClubKickedMemberResponse;
import com.example.own.club.dto.ClubMemberItemResponse;
import com.example.own.club.repository.ClubKickedMemberRepository;
import com.example.own.club.repository.ClubMemberRepository;
import com.example.own.club.repository.ClubRepository;
import com.example.own.global.config.ClockConfig;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.global.page.PageResponse;
import com.example.own.user.domain.User;
import com.example.own.user.repository.UserRepository;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 멤버 목록(클럽 멤버만, BR-48)과 강퇴 목록(클럽장·운영진만, BR-43). */
@Service
public class ClubRosterService {

    private final ClubRepository clubs;
    private final ClubMemberRepository members;
    private final ClubKickedMemberRepository kickedMembers;
    private final UserRepository users;
    private final ClubStaffCheck staffCheck;

    ClubRosterService(ClubRepository clubs, ClubMemberRepository members, ClubKickedMemberRepository kickedMembers,
                      UserRepository users, ClubStaffCheck staffCheck) {
        this.clubs = clubs;
        this.members = members;
        this.kickedMembers = kickedMembers;
        this.users = users;
        this.staffCheck = staffCheck;
    }

    @Transactional(readOnly = true)
    public PageResponse<ClubMemberItemResponse> members(long clubId, long userId, int page, int size) {
        requireClub(clubId);
        if (members.findByClubIdAndUserId(clubId, userId).isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_CLUB_MEMBER);
        }
        Page<ClubMember> found = members.findRoster(clubId, PageRequest.of(page, size));
        Map<Long, User> byId = usersById(found.map(ClubMember::getUserId).getContent());
        List<ClubMemberItemResponse> content = found.stream()
                // 없는 회원이 한 명 있다고 목록 전체가 실패하지 않게 건너뛴다
                .filter(member -> byId.containsKey(member.getUserId()))
                .map(member -> {
                    User user = byId.get(member.getUserId());
                    return new ClubMemberItemResponse(user.getId(), user.getNickname(), user.getProfileImageUrl(),
                            member.getRole(), ClockConfig.toSeoul(member.getJoinedAt()));
                })
                .toList();
        return PageResponse.of(content, page, size, found.getTotalElements());
    }

    @Transactional(readOnly = true)
    public PageResponse<ClubKickedMemberResponse> kickedMembers(long clubId, long userId, int page, int size) {
        requireClub(clubId);
        staffCheck.require(clubId, userId);
        Page<ClubKickedMember> found =
                kickedMembers.findByClubIdOrderByKickedAtDescIdDesc(clubId, PageRequest.of(page, size));
        Map<Long, User> byId = usersById(found.map(ClubKickedMember::getUserId).getContent());
        List<ClubKickedMemberResponse> content = found.stream()
                .filter(kicked -> byId.containsKey(kicked.getUserId()))
                .map(kicked -> {
                    User user = byId.get(kicked.getUserId());
                    return new ClubKickedMemberResponse(user.getId(), user.getNickname(), user.getProfileImageUrl(),
                            ClockConfig.toSeoul(kicked.getKickedAt()));
                })
                .toList();
        return PageResponse.of(content, page, size, found.getTotalElements());
    }

    private void requireClub(long clubId) {
        if (!clubs.existsById(clubId)) {
            throw new BusinessException(ErrorCode.CLUB_NOT_FOUND);
        }
    }

    private Map<Long, User> usersById(List<Long> ids) {
        return users.findAllById(ids).stream().collect(Collectors.toMap(User::getId, Function.identity()));
    }
}
