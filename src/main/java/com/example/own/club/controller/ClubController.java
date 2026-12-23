package com.example.own.club.controller;

import com.example.own.club.dto.ClubCreateRequest;
import com.example.own.club.dto.ClubDetailResponse;
import com.example.own.club.dto.ClubImageResponse;
import com.example.own.club.dto.ClubUpdateRequest;
import com.example.own.club.service.ClubCreateService;
import com.example.own.club.service.ClubEditService;
import com.example.own.club.service.ClubImageService;
import com.example.own.club.service.ClubQueryService;
import com.example.own.global.security.CurrentUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** 클럽 (contracts/api/09-club.md). */
@RestController
public class ClubController {

    private final ClubCreateService createService;
    private final ClubQueryService queryService;
    private final ClubEditService editService;
    private final ClubImageService imageService;

    ClubController(ClubCreateService createService, ClubQueryService queryService, ClubEditService editService,
                   ClubImageService imageService) {
        this.createService = createService;
        this.queryService = queryService;
        this.editService = editService;
        this.imageService = imageService;
    }

    /** 클럽 만들기. 회원이면 누구나 만들고, 만든 사람이 클럽장이 된다. */
    @PostMapping("/v1/clubs")
    @ResponseStatus(HttpStatus.CREATED)
    public ClubDetailResponse create(@CurrentUser Long userId, @Valid @RequestBody ClubCreateRequest request) {
        return createService.create(userId, request);
    }

    /** 클럽 사진 올리기. multipart/form-data, 파일 필드 이름은 file. 받은 주소를 만들기·수정의 imageUrl에 넣는다. */
    @PostMapping("/v1/clubs/images")
    @ResponseStatus(HttpStatus.CREATED)
    public ClubImageResponse uploadImage(@CurrentUser Long userId,
                                         @RequestPart(name = "file", required = false) MultipartFile file) {
        return imageService.upload(userId, file);
    }

    /** 클럽 상세. 로그인 없이도 볼 수 있고, 로그인했으면 내 역할과 가입할 수 있는지가 함께 나간다. */
    @GetMapping("/v1/clubs/{clubId}")
    public ClubDetailResponse detail(@PathVariable long clubId, @CurrentUser(required = false) Long userId) {
        return queryService.detail(clubId, userId);
    }

    /** 클럽 정보 수정. 클럽장과 운영진만 할 수 있다. 보낸 필드만 바뀐다. */
    @PatchMapping("/v1/clubs/{clubId}")
    public ClubDetailResponse edit(@PathVariable long clubId, @CurrentUser Long userId,
                                   @Valid @RequestBody ClubUpdateRequest request) {
        return editService.edit(clubId, userId, request);
    }
}
