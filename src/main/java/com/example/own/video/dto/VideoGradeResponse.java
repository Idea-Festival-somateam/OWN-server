package com.example.own.video.dto;

import com.example.own.user.domain.Level;
import com.example.own.video.domain.VideoMotion;
import java.util.List;

/** 프로필 sportRecords의 videoGrade. 누구나 보므로 등급만 있다 (PRD v2 BR-107) */
public record VideoGradeResponse(Level level, List<Motion> motions) {

    public record Motion(VideoMotion motion, String name, Level level) {
    }
}
