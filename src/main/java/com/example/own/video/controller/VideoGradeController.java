package com.example.own.video.controller;

import com.example.own.global.persistence.DeadlockRetry;
import com.example.own.global.security.CurrentUser;
import com.example.own.user.domain.Sport;
import com.example.own.video.domain.VideoMotion;
import com.example.own.video.dto.MyVideoGradesResponse;
import com.example.own.video.dto.VideoAnalysisResponse;
import com.example.own.video.dto.VideoAnalysisStartedResponse;
import com.example.own.video.dto.VideoMotionsResponse;
import com.example.own.video.service.VideoAnalysisService;
import com.example.own.video.service.VideoGrades;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** AI 영상 등급 API (contracts/api/13-video-grade.md) */
@RestController
public class VideoGradeController {

    private final VideoAnalysisService analyses;
    private final VideoGrades grades;

    VideoGradeController(VideoAnalysisService analyses, VideoGrades grades) {
        this.analyses = analyses;
        this.grades = grades;
    }

    /** 종목별 동작 목록과 사진 기준. 로그인 없이 본다. */
    @GetMapping("/v1/ai/video-motions")
    public VideoMotionsResponse motions() {
        return VideoMotionsResponse.create();
    }

    /** 사진을 보내 분석을 시작한다. 결과는 분석이 끝난 뒤 따로 받는다. */
    @PostMapping("/v1/ai/video-analyses")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public VideoAnalysisStartedResponse analyze(@CurrentUser Long userId, @RequestParam Sport sport,
                                                @RequestParam VideoMotion motion,
                                                @RequestParam(defaultValue = "false") boolean consent,
                                                @RequestParam(name = "frames", required = false)
                                                List<MultipartFile> frames) {
        return analyses.start(userId, sport, motion, consent, frames);
    }

    @GetMapping("/v1/ai/video-analyses/{analysisId}")
    public VideoAnalysisResponse analysis(@CurrentUser Long userId, @PathVariable long analysisId) {
        return grades.analysis(analysisId, userId);
    }

    @GetMapping("/v1/me/video-grades")
    public MyVideoGradesResponse mine(@CurrentUser Long userId) {
        return grades.mine(userId);
    }

    @DeleteMapping("/v1/me/video-grades/{motion}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@CurrentUser Long userId, @PathVariable VideoMotion motion) {
        // 분석 완료와 겹쳐 교착으로 되돌려지면 다시 한다
        DeadlockRetry.run(() -> {
            grades.delete(userId, motion);
            return null;
        });
    }
}
