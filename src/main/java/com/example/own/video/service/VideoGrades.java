package com.example.own.video.service;

import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.user.domain.Level;
import com.example.own.user.domain.Sport;
import com.example.own.video.domain.ScoreAverage;
import com.example.own.video.domain.VideoAnalysis;
import com.example.own.video.domain.VideoMotion;
import com.example.own.video.dto.MyVideoGradesResponse;
import com.example.own.video.dto.VideoAnalysisResponse;
import com.example.own.video.dto.VideoGradeResponse;
import com.example.own.video.repository.VideoAnalysisRepository;
import com.example.own.video.repository.VideoConsentRepository;
import java.util.Collection;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * AI 영상 등급 조회와 지우기 (PRD v2 BR-107, BR-110, BR-111). 종목 등급은 저장하지 않고 동작별 최신 결과로 그때그때 계산한다.
 * 그래서 새 결과가 나오거나 결과를 지우면 바로 바뀐다.
 */
@Service
public class VideoGrades {

    private static final List<VideoMotion> ALL = List.of(VideoMotion.values());

    private final VideoAnalysisRepository analyses;
    private final VideoConsentRepository consents;

    VideoGrades(VideoAnalysisRepository analyses, VideoConsentRepository consents) {
        this.analyses = analyses;
        this.consents = consents;
    }

    /** @throws BusinessException VIDEO_ANALYSIS_NOT_FOUND: 없거나 남의 분석 */
    @Transactional(readOnly = true)
    public VideoAnalysisResponse analysis(long analysisId, long userId) {
        return analyses.findByIdAndUserId(analysisId, userId).map(VideoAnalysisResponse::from)
                .orElseThrow(() -> new BusinessException(ErrorCode.VIDEO_ANALYSIS_NOT_FOUND));
    }

    @Transactional(readOnly = true)
    public MyVideoGradesResponse mine(long userId) {
        return MyVideoGradesResponse.of(consents.existsById(userId), analyses.findLatest(List.of(userId), ALL));
    }

    /** 그 동작의 결과를 예전 것까지 지운다. 분석 중인 것은 남긴다. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void delete(long userId, VideoMotion motion) {
        analyses.deleteFinished(userId, motion);
    }

    /** 프로필에 보이는 등급. 결과가 있는 종목만, 최근에 분석한 순 */
    @Transactional(readOnly = true)
    public Map<Sport, VideoGradeResponse> publicOf(long userId) {
        Map<Sport, VideoGradeResponse> grades = new LinkedHashMap<>();
        latestBySport(userId).forEach((sport, latest) -> grades.put(sport, new VideoGradeResponse(level(latest),
                latest.stream().map(a -> new VideoGradeResponse.Motion(a.getMotion(), a.getMotion().displayName(),
                        level(List.of(a)))).toList())));
        return grades;
    }

    /** 종목 등급. 결과가 있는 종목만 담는다 */
    @Transactional(readOnly = true)
    public Map<Sport, Level> levelsOf(long userId) {
        Map<Sport, Level> levels = new EnumMap<>(Sport.class);
        latestBySport(userId).forEach((sport, latest) -> levels.put(sport, level(latest)));
        return levels;
    }

    /** 여러 사람의 한 종목 등급. 결과가 있는 사람만 담는다 */
    @Transactional(readOnly = true)
    public Map<Long, Level> levelsOf(Collection<Long> userIds, Sport sport) {
        List<VideoMotion> motions = VideoMotion.of(sport);
        if (motions.isEmpty() || userIds.isEmpty()) {
            return Map.of();
        }
        return analyses.findLatestScores(userIds, motions).stream()
                .collect(Collectors.groupingBy(VideoAnalysisRepository.UserScores::userId,
                        Collectors.collectingAndThen(
                                Collectors.mapping(VideoAnalysisRepository.UserScores::scores, Collectors.toList()),
                                scores -> ScoreAverage.of(scores).level())));
    }

    private Map<Sport, List<VideoAnalysis>> latestBySport(long userId) {
        return analyses.findLatest(List.of(userId), ALL).stream()
                .collect(Collectors.groupingBy(VideoAnalysis::getSport, LinkedHashMap::new, Collectors.toList()));
    }

    private static Level level(List<VideoAnalysis> latest) {
        return ScoreAverage.of(latest.stream().map(VideoAnalysis::getScores).toList()).level();
    }
}
