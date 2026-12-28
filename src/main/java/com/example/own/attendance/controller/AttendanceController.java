package com.example.own.attendance.controller;

import com.example.own.attendance.dto.AttendanceDeputyRequest;
import com.example.own.attendance.dto.AttendanceRecordRequest;
import com.example.own.attendance.dto.AttendanceResponse;
import com.example.own.attendance.dto.CheckInRequest;
import com.example.own.attendance.dto.QrOpenRequest;
import com.example.own.attendance.dto.QrResponse;
import com.example.own.attendance.service.AttendanceQrService;
import com.example.own.attendance.service.AttendanceService;
import com.example.own.global.security.CurrentUser;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 출석 보기·기록과 대리인 (contracts/api/10-game-record.md). 요청한 사람은 늘 토큰의 사용자다. */
@RestController
@RequestMapping("/v1/posts/{postId}/attendance")
public class AttendanceController {

    private final AttendanceService service;
    private final AttendanceQrService qr;

    AttendanceController(AttendanceService service, AttendanceQrService qr) {
        this.service = service;
        this.qr = qr;
    }

    /** 방장이 출석 QR 만들기 */
    @PostMapping("/qr")
    public QrResponse openQr(@PathVariable long postId, @CurrentUser Long userId,
                             @Valid @RequestBody QrOpenRequest request) {
        return qr.open(postId, userId, request.latitude(), request.longitude());
    }

    /** 참가자가 QR 찍기 */
    @PostMapping("/check-in")
    public AttendanceResponse checkIn(@PathVariable long postId, @CurrentUser Long userId,
                                      @Valid @RequestBody CheckInRequest request) {
        return qr.checkIn(postId, userId, request.token());
    }

    /** "방장이 안 왔어요" */
    @PostMapping("/host-absent")
    public AttendanceResponse reportHostAbsent(@PathVariable long postId, @CurrentUser Long userId) {
        return qr.reportHostAbsent(postId, userId);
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
