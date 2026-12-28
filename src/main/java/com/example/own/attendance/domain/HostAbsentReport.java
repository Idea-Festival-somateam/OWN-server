package com.example.own.attendance.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/** 참가자 한 명이 "방장이 안 왔어요"를 누른 기록 */
@Entity
@Table(name = "host_absent_reports",
        uniqueConstraints = @UniqueConstraint(name = "uk_host_absent_reports_post_user",
                columnNames = {"post_id", "user_id"}))
public class HostAbsentReport {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "post_id", nullable = false, updatable = false)
    private Long postId;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    protected HostAbsentReport() {
    }

    public HostAbsentReport(long postId, long userId) {
        this.postId = postId;
        this.userId = userId;
    }

    public Long getUserId() {
        return userId;
    }
}
