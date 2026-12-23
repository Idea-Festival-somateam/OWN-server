package com.example.own.attendance.controller;

import com.example.own.attendance.dto.AttendanceDeputyRequest;
import com.example.own.attendance.dto.AttendanceRecordRequest;
import com.example.own.attendance.dto.AttendanceResponse;
import com.example.own.attendance.service.AttendanceService;
import com.example.own.global.security.CurrentUser;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 출석 보기·기록과 대리인 (contracts/api/10-game-record.md). 요청한 사람은 늘 토큰의 사용자다. */
@RestController
@RequestMapping("/v1/posts/{postId}/attendance")
public class AttendanceController {

    private final AttendanceService service;

    AttendanceController(AttendanceService service) {
        this.service = service;
    }

    /** 출석 보기 */
    @GetMapping
    public AttendanceResponse get(@PathVariable long postId, @CurrentUser Long userId) {
        return service.get(postId, userId);
    }

    /** 출석 기록·수정 */
    @PutMapping
    public AttendanceResponse record(@PathVariable long postId, @CurrentUser Long userId,
                                     @Valid @RequestBody AttendanceRecordRequest request) {
        return service.record(postId, userId, request.records());
    }

    /** 대리인 지정·변경 */
    @PutMapping("/deputy")
    public AttendanceResponse assignDeputy(@PathVariable long postId, @CurrentUser Long userId,
                                           @Valid @RequestBody AttendanceDeputyRequest request) {
        return service.assignDeputy(postId, userId, request.userId());
    }

    /** 대리인 해제 */
    @DeleteMapping("/deputy")
    public AttendanceResponse removeDeputy(@PathVariable long postId, @CurrentUser Long userId) {
        return service.removeDeputy(postId, userId);
    }
}
