package com.example.own.user.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.own.support.GwangjuRegions;
import com.example.own.support.UserRows;
import com.example.own.user.domain.Level;
import com.example.own.user.domain.PreferredTime;
import com.example.own.user.domain.Region;
import com.example.own.user.domain.Sport;
import com.example.own.user.domain.SportPreference;
import com.example.own.user.dto.UpdatePreferencesRequest;
import com.example.own.user.dto.UpdatePreferencesRequest.SportItem;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 같은 회원이 PUT /v1/me/preferences를 동시에 여러 번 보낼 때 (버튼 두 번 누름, 앱 재시도).
 * 회원 행 쓰기 락이 없으면 요청끼리 같은 옛 목록을 보고 각자 바뀐 칸만 고쳐서, 목록이 섞이거나 display_order에 빈 번호가 생긴다.
 * 끝난 뒤 세 목록은 모두 한 요청의 값이어야 하고, display_order는 0부터 빈칸 없이 이어져야 한다.
 * <p>
 * 테스트 DB는 H2(MySQL 모드)라 락 동작이 MySQL과 다를 수 있다.
 */
@Tag("concurrency")
@SpringBootTest
class PreferencesConcurrencyTest {

    private static final int THREADS = 16;

    @Autowired
    PreferencesService preferencesService;

    @Autowired
    JdbcTemplate jdbc;

    long userId;

    @BeforeEach
    void setUp() {
        userId = UserRows.insert(jdbc, "동시저장");
        UserRows.insertRegions(jdbc, userId, GwangjuRegions.DONG_GU, GwangjuRegions.SEO_GU, GwangjuRegions.NAM_GU);
        UserRows.insertSports(jdbc, userId,
                new SportPreference(Sport.SOCCER, null, Level.ENTRY),
                new SportPreference(Sport.TENNIS, null, Level.BEGINNER),
                new SportPreference(Sport.OTHER, "요가", Level.ADVANCED));
        UserRows.insertPreferredTimes(jdbc, userId, PreferredTime.WEEKDAY_MORNING, PreferredTime.WEEKEND_NIGHT);
    }

    @AfterEach
    void tearDown() {
        for (String table : List.of("user_regions", "user_sports", "user_preferred_times")) {
            jdbc.update("delete from " + table + " where user_id = ?", userId);
        }
        jdbc.update("delete from users where id = ?", userId);
    }

    @RepeatedTest(5)
    void 같은_회원이_동시에_저장해도_한_요청의_값만_빈칸_없이_남는다() throws Exception {
        List<UpdatePreferencesRequest> requests = IntStream.range(0, THREADS)
                .mapToObj(PreferencesConcurrencyTest::request)
                .toList();

        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        CountDownLatch ready = new CountDownLatch(THREADS);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> results = new ArrayList<>();
        for (UpdatePreferencesRequest request : requests) {
            results.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                preferencesService.updatePreferences(userId, request);
                return null;
            }));
        }
        ready.await();
        start.countDown();
        pool.shutdown();
        assertThat(pool.awaitTermination(30, TimeUnit.SECONDS)).isTrue();

        // 모두 성공해야 한다 (데드락·락 타임아웃·PK 중복이 나오면 여기서 실패한다)
        for (Future<?> result : results) {
            result.get();
        }

        List<String> regions = column("user_regions", "region");
        List<String> sports = column("user_sports", "sport");
        List<String> times = column("user_preferred_times", "preferred_time");

        assertThat(orders("user_regions")).isEqualTo(IntStream.range(0, regions.size()).boxed().toList());
        assertThat(orders("user_sports")).isEqualTo(IntStream.range(0, sports.size()).boxed().toList());
        assertThat(orders("user_preferred_times")).isEqualTo(IntStream.range(0, times.size()).boxed().toList());

        // 세 목록이 모두 같은 한 요청에서 온 값이어야 한다
        assertThat(requests).anySatisfy(request -> {
            assertThat(regions).isEqualTo(request.regions().stream().map(Region::code).toList());
            assertThat(sports).isEqualTo(request.sports().stream().map(s -> s.sport().name()).toList());
            assertThat(times).isEqualTo(request.preferredTimes().stream().map(Enum::name).toList());
        });
    }

    /** 요청마다 길이와 순서가 다른 목록. 같은 칸을 서로 다른 값으로 고치거나 지우게 만든다. */
    private static UpdatePreferencesRequest request(int i) {
        // 활동 지역은 5개까지라(BR-17) 서로 다른 5개 구 안에서 길이와 순서를 바꾼다
        Region[] allRegions = {GwangjuRegions.DONG_GU, GwangjuRegions.SEO_GU, GwangjuRegions.NAM_GU, GwangjuRegions.BUK_GU, GwangjuRegions.GWANGSAN_GU};
        List<Region> regions = IntStream.range(0, i % allRegions.length + 1)
                .mapToObj(k -> allRegions[(i + k) % allRegions.length])
                .toList();

        Sport[] fixed = {Sport.BADMINTON, Sport.SOCCER, Sport.TENNIS, Sport.RUNNING, Sport.SWIMMING, Sport.HIKING};
        List<SportItem> sports = IntStream.range(0, i % 4)
                .mapToObj(k -> new SportItem(fixed[(i + k) % fixed.length], null, Level.values()[k % 4]))
                .toList();

        PreferredTime[] allTimes = PreferredTime.values();
        List<PreferredTime> times = IntStream.range(0, (i * 3) % allTimes.length)
                .mapToObj(k -> allTimes[(i + k) % allTimes.length])
                .toList();
        return new UpdatePreferencesRequest(regions, sports, times);
    }

    private List<String> column(String table, String column) {
        return jdbc.queryForList("select " + column + " from " + table + " where user_id = ? order by display_order",
                String.class, userId);
    }

    private List<Integer> orders(String table) {
        return jdbc.queryForList("select display_order from " + table + " where user_id = ? order by display_order",
                Integer.class, userId);
    }
}
