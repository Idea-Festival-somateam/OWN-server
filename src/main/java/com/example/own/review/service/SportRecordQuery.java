package com.example.own.review.service;

import com.example.own.attendance.domain.AttendancePolicy;
import com.example.own.grade.service.OwnLevels;
import com.example.own.review.dto.SportRecordResponse;
import com.example.own.review.repository.GameReviewRepository;
import com.example.own.review.repository.GameReviewRepository.Received;
import com.example.own.review.repository.MvpVoteRepository;
import com.example.own.review.repository.MvpVoteRepository.Tally;
import com.example.own.user.domain.Level;
import com.example.own.user.domain.Sport;
import com.example.own.user.domain.User;
import com.example.own.video.dto.VideoGradeResponse;
import com.example.own.video.service.VideoGrades;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * 프로필의 종목별 경기 기록 (PRD v2 BR-70, BR-71). 관심 종목과 평가·MVP 기록이 있는 종목을 주고,
 * 기타는 sportOther마다 따로 센다. 평가 기한이 끝난 경기만 센다.
 */
@Component
public class SportRecordQuery {

    /** 평균 활약도와 수준 비교를 보여 주기 시작하는 경기 수 (BR-71) */
    static final int MIN_RATED_GAMES = 3;

    private final GameReviewRepository reviews;
    private final MvpVoteRepository votes;
    private final Clock clock;
    private final OwnLevels ownLevels;

    private final VideoGrades videoGrades;

    SportRecordQuery(GameReviewRepository reviews, MvpVoteRepository votes, Clock clock, OwnLevels ownLevels,
                     VideoGrades videoGrades) {
        this.videoGrades = videoGrades;
        this.ownLevels = ownLevels;
        this.reviews = reviews;
        this.votes = votes;
        this.clock = clock;
    }

    /** 기타 종목 이름은 선호 조건 저장처럼 영문 대소문자만 다르면 같은 종목이다. */
    private record Key(Sport sport, String sportOther) {

        static Key of(Sport sport, String sportOther) {
            return new Key(sport, sportOther == null ? null : lowerAscii(sportOther));
        }

        private static String lowerAscii(String value) {
            StringBuilder result = new StringBuilder(value);
            for (int i = 0; i < result.length(); i++) {
                char c = result.charAt(i);
                if (c >= 'A' && c <= 'Z') {
                    result.setCharAt(i, (char) (c - 'A' + 'a'));
                }
            }
            return result.toString();
        }
    }

    public List<SportRecordResponse> of(User user) {
        Instant recordedBefore = clock.instant().minus(AttendancePolicy.REVIEW_PERIOD);
        Map<Key, Level> levels = new LinkedHashMap<>();
        // 응답에 쓸 이름. 관심 종목에 있으면 그 표기를, 아니면 모집글의 표기를 쓴다
        Map<Key, String> names = new HashMap<>();
        user.getSports().forEach(preference -> {
            Key key = Key.of(preference.getSport(), preference.getSportOther());
            levels.put(key, preference.getLevel());
            names.put(key, preference.getSportOther());
        });

        Map<Key, List<Received>> received = reviews.findReceived(user.getId(), recordedBefore).stream()
                .collect(Collectors.groupingBy(item -> {
                    Key key = Key.of(item.sport(), item.sportOther());
                    names.putIfAbsent(key, item.sportOther());
                    return key;
                },
                        LinkedHashMap::new, Collectors.toList()));
        Map<Key, Integer> mvpCounts = new LinkedHashMap<>();
        votes.findTalliesOfGamesVotedFor(user.getId(), recordedBefore).stream()
                .collect(Collectors.groupingBy(Tally::postId))
                .values()
                .forEach(game -> {
                    long top = game.stream().mapToLong(Tally::votes).max().orElse(0);
                    // 공동 MVP도 센다 (BR-61)
                    game.stream()
                            .filter(tally -> tally.targetId() == user.getId() && tally.votes() == top)
                            .forEach(tally -> {
                                Key key = Key.of(tally.sport(), tally.sportOther());
                                names.putIfAbsent(key, tally.sportOther());
                                mvpCounts.merge(key, 1, Integer::sum);
                            });
                });

        List<Key> keys = new ArrayList<>(levels.keySet());
        received.keySet().stream().filter(key -> !keys.contains(key)).forEach(keys::add);
        mvpCounts.keySet().stream().filter(key -> !keys.contains(key)).forEach(keys::add);
        Map<Sport, VideoGradeResponse> videos = videoGrades.publicOf(user.getId());
        videos.keySet().stream().map(sport -> Key.of(sport, null)).filter(key -> !keys.contains(key)).forEach(keys::add);
        // 경기 결과가 반영된 종목은 그 등급, 아니면 영상 등급, 그것도 없으면 본인 수준이다. 관심 종목에서 지워도 반영된 등급은 남는다
        Map<Sport, Level> graded = ownLevels.gradedOf(user.getId());
        return keys.stream()
                .map(key -> record(key, names.get(key), graded.getOrDefault(key.sport(), levels.get(key)), received.getOrDefault(key, List.of()),
                        mvpCounts.getOrDefault(key, 0), videos.get(key.sport())))
                .toList();
    }

    private static SportRecordResponse record(Key key, String name, Level level, List<Received> received,
                                              int mvpCount, VideoGradeResponse videoGrade) {
        int games = (int) received.stream().map(Received::postId).distinct().count();
        boolean shown = games >= MIN_RATED_GAMES;
        return new SportRecordResponse(key.sport(), name, key.sport() == Sport.OTHER ? null : level, games,
                shown ? Scores.average(received.stream().map(Received::performance).toList()) : null,
                shown ? Scores.counts(received.stream().map(Received::levelComparison).toList()) : null,
                mvpCount, videoGrade);
    }
}
