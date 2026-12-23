package com.example.own.user.controller;

import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.user.domain.RegionCatalog;
import com.example.own.user.domain.RegionLevel;
import com.example.own.user.dto.RegionResponse;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 지역 3단계 목록: 시·도 → 시·군·구 → 읍·면·동 (이슈 #72, contracts/api/02-profile.md, PRD BR-17, FR-PROF-04·FR-POST-07).
 * 서비스 지역은 전국이다. 권한은 '공개'다. SecurityConfig의 공개 목록에 들어 있다.
 * 목록은 {@link RegionCatalog}(행정동 데이터 파일)에서 오고 DB를 읽지 않는다. 응답은 앱이 뜰 때 한 번 만들어 둔다.
 * 시·군·구 code는 Region 값(5자리)과 같다. 모집글·활동 지역에는 이 code를 그대로 보낸다.
 * 읍·면·동 code(10자리)는 어떤 쓰기 API도 받지 않는다. 저장은 시·군·구까지라(BR-17) 고르는 화면에 보여 주는 용도다.
 * parentCode가 없으면 MissingServletRequestParameterException, 비었거나 없는 코드면 INVALID_REQUEST(400)다.
 */
@RestController
public class RegionHierarchyController {

    private final List<RegionResponse> sidos;
    private final Map<String, List<RegionResponse>> sigungusBySido;
    private final Map<String, List<RegionResponse>> dongsBySigungu;

    RegionHierarchyController() {
        RegionCatalog catalog = RegionCatalog.get();
        this.sidos = catalog.sidos().stream()
                .map(sido -> new RegionResponse(sido.code(), sido.name(), null, RegionLevel.SIDO))
                .toList();
        Map<String, List<RegionResponse>> sigungus = new HashMap<>();
        for (var sido : catalog.sidos()) {
            sigungus.put(sido.code(), catalog.sigungusOf(sido.code()).stream()
                    .map(region -> new RegionResponse(region.code(), region.sigunguName(), sido.code(), RegionLevel.SIGUNGU))
                    .toList());
        }
        Map<String, List<RegionResponse>> dongs = new HashMap<>();
        for (var region : catalog.sigungus()) {
            dongs.put(region.code(), catalog.dongsOf(region.code()).stream()
                    .map(dong -> new RegionResponse(dong.code(), dong.name(), region.code(), RegionLevel.DONG))
                    .toList());
        }
        this.sigungusBySido = Map.copyOf(sigungus);
        this.dongsBySigungu = Map.copyOf(dongs);
    }

    @GetMapping("/v1/regions/sido")
    public List<RegionResponse> sidos() {
        return sidos;
    }

    /** @param parentCode 시·도 코드 2자리 */
    @GetMapping("/v1/regions/sigungu")
    public List<RegionResponse> sigungus(@RequestParam String parentCode) {
        return found(sigungusBySido.get(parentCode));
    }

    /** @param parentCode 시·군·구 코드 5자리 */
    @GetMapping("/v1/regions/dong")
    public List<RegionResponse> dongs(@RequestParam String parentCode) {
        return found(dongsBySigungu.get(parentCode));
    }

    private static List<RegionResponse> found(List<RegionResponse> list) {
        if (list == null) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
        return list;
    }
}
