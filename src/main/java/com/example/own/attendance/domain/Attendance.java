package com.example.own.attendance.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/** 한 모임에서 한 사람의 출석 상태 (PRD v2 BR-57). 작성자도 한 줄 갖는다. */
@Entity
@Table(name = "attendances",
        uniqueConstraints = @UniqueConstraint(name = "uk_attendances_post_user", columnNames = {"post_id", "user_id"}),
        // 출석률이 사용자로 찾는다
        indexes = @Index(name = "idx_attendances_user", columnList = "user_id"))
public class Attendance {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "post_id", nullable = false, updatable = false)
    private Long postId;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AttendanceStatus status;

    protected Attendance() {
    }

    public Attendance(long postId, long userId, AttendanceStatus status) {
        this.postId = postId;
        this.userId = userId;
        this.status = status;
    }

    public void changeStatus(AttendanceStatus status) {
        this.status = status;
    }

    public Long getUserId() {
        return userId;
    }

    public AttendanceStatus getStatus() {
        return status;
    }
}
