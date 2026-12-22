package com.example.own.user.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.own.user.domain.RegionDongs.Dong;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** 광주 행정동 목록의 모양 검사 (RegionDongs, 행정동 코드 2026-10-01 기준). */
class RegionDongsTest {

    /** 행정동 코드 앞 5자리 = 시·군·구 코드. 구마다 자기 코드로 시작해야 한다. */
    private static final Map<Region, String> SIGUNGU_CODE = Map.of(
            Region.DONG_GU, "12210",
            Region.SEO_GU, "12240",
            Region.NAM_GU, "12270",
            Region.BUK_GU, "12300",
            Region.GWANGSAN_GU, "12330");

    @Test
    void 광주_5개_구_모두_목록이_있고_합쳐서_96개다() {
        int total = 0;
        for (Region region : Region.values()) {
            assertThat(RegionDongs.of(region)).isNotEmpty();
            total += RegionDongs.of(region).size();
        }
        assertThat(total).isEqualTo(96);
    }

    @Test
    void 행정동_코드는_10자리이고_자기_구_코드로_시작하고_구_안에서_오름차순이다() {
        for (Region region : Region.values()) {
            List<String> codes = RegionDongs.of(region).stream().map(Dong::code).toList();
            assertThat(codes).allSatisfy(code -> assertThat(code).hasSize(10).startsWith(SIGUNGU_CODE.get(region)));
            assertThat(codes).isSorted();
        }
    }

    @Test
    void 행정동_코드는_전체에서_겹치지_않는다() {
        List<String> codes = Arrays.stream(Region.values())
                .flatMap(region -> RegionDongs.of(region).stream())
                .map(Dong::code)
                .toList();
        assertThat(codes).doesNotHaveDuplicates();
    }

    @Test
    void 시도는_광주뿐이고_시군구는_Region_전부다() {
        assertThat(Sido.values()).containsExactly(Sido.GWANGJU);
        assertThat(Sido.GWANGJU.sigungus()).containsExactly(Region.values());
    }
}
