package com.example.own.user.controller;

import com.example.own.user.domain.Region;
import com.example.own.user.domain.RegionDongs;
import com.example.own.user.domain.RegionLevel;
import com.example.own.user.domain.Sido;
import com.example.own.user.dto.RegionResponse;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 지역 3단계 목록: 시·도 → 시·군·구 → 읍·면·동 (이슈 #72, contracts/api/02-profile.md, PRD FR-PROF-04·FR-POST-07, BR-17).
 * 권한은 '공개'다. SecurityConfig의 공개 목록에 들어 있다.
 * 목록은 코드에 고정된 값이라 DB를 읽지 않는다. 앱이 뜰 때 한 번 만들어 둔다.
 * 시·군·구 code는 Region 값과 같다. 모집글·활동 지역에는 이 code를 그대로 보낸다.
 * 읍·면·동 code는 어떤 쓰기 API도 받지 않는다. PRD가 지역을 구 단위로 정해서(BR-16·17), 화면에 보여 주는 용도다.
 * parentCode는 enum으로 받아서, 없는 코드는 GlobalExceptionHandler가 INVALID_REQUEST(400)로 돌려준다.
 */
@RestController
public class RegionHierarchyController {

    private static final List<RegionResponse> SIDOS = Arrays.stream(Sido.values())
            .map(sido -> new RegionResponse(sido.name(), sido.displayName(), null, RegionLevel.SIDO))
            .toList();

    private static final Map<Sido, List<RegionResponse>> SIGUNGUS = new EnumMap<>(Sido.class);

    private static final Map<Region, List<RegionResponse>> DONGS = new EnumMap<>(Region.class);

    static {
        for (Sido sido : Sido.values()) {
            SIGUNGUS.put(sido, sido.sigungus().stream()
                    .map(region -> new RegionResponse(region.name(), region.displayName(), sido.name(),
                            RegionLevel.SIGUNGU))
                    .toList());
        }
        for (Region region : Region.values()) {
            DONGS.put(region, RegionDongs.of(region).stream()
                    .map(dong -> new RegionResponse(dong.code(), dong.name(), region.name(), RegionLevel.DONG))
                    .toList());
        }
    }

    @GetMapping("/v1/regions/sido")
    public List<RegionResponse> sidos() {
        return SIDOS;
    }

    @GetMapping("/v1/regions/sigungu")
    public List<RegionResponse> sigungus(@RequestParam Sido parentCode) {
        return SIGUNGUS.get(parentCode);
    }

    @GetMapping("/v1/regions/dong")
    public List<RegionResponse> dongs(@RequestParam Region parentCode) {
        return DONGS.get(parentCode);
    }
}
