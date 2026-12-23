package com.example.own.user.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** 전국 행정구역 목록과 Region 값 (PRD BR-17, 행정동 2026-10-01 기준). */
class RegionCatalogTest {

    private final RegionCatalog catalog = RegionCatalog.get();

    @Test
    void 전국은_시도_16개_시군구_256개_읍면동_3559개다() {
        assertThat(catalog.sidos()).hasSize(16);
        assertThat(catalog.sigungus()).hasSize(256);
        assertThat(catalog.sigungus().stream().mapToInt(region -> catalog.dongsOf(region.code()).size()).sum())
                .isEqualTo(3559);
    }

    @Test
    void 코드는_단계마다_겹치지_않고_위_단계_코드로_시작한다() {
        Set<String> sigunguCodes = new HashSet<>();
        Set<String> dongCodes = new HashSet<>();
        for (Sido sido : catalog.sidos()) {
            List<Region> sigungus = catalog.sigungusOf(sido.code());
            assertThat(sigungus).isNotEmpty();
            for (Region region : sigungus) {
                assertThat(region.code()).hasSize(5).startsWith(sido.code());
                assertThat(region.sido()).isEqualTo(sido);
                assertThat(sigunguCodes.add(region.code())).isTrue();
                List<Dong> dongs = catalog.dongsOf(region.code());
                assertThat(dongs).isNotEmpty();
                for (Dong dong : dongs) {
                    assertThat(dong.code()).hasSize(10).startsWith(region.code());
                    assertThat(dong.sigunguCode()).isEqualTo(region.code());
                    assertThat(dongCodes.add(dong.code())).isTrue();
                }
            }
        }
        assertThat(sigunguCodes).hasSize(256);
    }

    @Test
    void 전국_시군구_목록은_시도_순서대로_시도별_목록을_이어_붙인_것이다() {
        List<Region> grouped = catalog.sidos().stream().flatMap(sido -> catalog.sigungusOf(sido.code()).stream()).toList();

        assertThat(catalog.sigungus()).containsExactlyElementsOf(grouped);
        assertThat(Region.values()).containsExactlyElementsOf(grouped);
    }

    @Test
    void 원본에서_다른_시도_사이에_끼어_있던_시군구도_자기_시도_안에_있다() {
        // 원본은 2026년 이전 코드 순서라 이 줄들이 다른 시·도 사이나 파일 끝에 있다
        assertThat(catalog.sigungusOf("12")).extracting(Region::code).startsWith("12210", "12240", "12270", "12300", "12330", "12110");
        assertThat(catalog.sigungusOf("27")).extracting(Region::sigunguName).endsWith("군위군");
        assertThat(catalog.sigungusOf("41")).extracting(Region::code).endsWith("41192", "41194", "41196");
        List<String> codes = catalog.sigungus().stream().map(Region::code).toList();
        assertThat(codes.indexOf("12110")).isEqualTo(codes.indexOf("12330") + 1);
    }

    @Test
    void 시군구_이름이_같아도_코드와_시도를_붙인_이름으로_구분된다() {
        List<Region> bukGus = catalog.sigungus().stream().filter(region -> region.sigunguName().equals("북구")).toList();

        assertThat(bukGus).extracting(Region::displayName)
                .containsExactlyInAnyOrder("부산 북구", "대구 북구", "광주 북구", "울산 북구");
        assertThat(catalog.sigungus()).extracting(Region::displayName).doesNotHaveDuplicates();
    }

    @ParameterizedTest
    @CsvSource({
            "11680, 강남구, 서울 강남구",
            "12300, 북구, 광주 북구",
            "12110, 목포시, 전남 목포시",
            "36110, 세종시, 세종",
            "41281, 고양시 덕양구, 경기 고양시 덕양구",
            "50110, 제주시, 제주 제주시"
    })
    void 코드로_찾으면_이름과_시도를_붙인_이름을_준다(String code, String name, String displayName) {
        Region region = Region.of(code);

        assertThat(region.code()).isEqualTo(code);
        assertThat(region.sigunguName()).isEqualTo(name);
        assertThat(region.displayName()).isEqualTo(displayName);
        assertThat(region).isSameAs(catalog.sigungu(code));
    }

    @Test
    void 옛_광주_5개_구는_통합특별시의_코드다() {
        assertThat(List.of("12210", "12240", "12270", "12300", "12330")).extracting(code -> Region.of(code).displayName())
                .containsExactly("광주 동구", "광주 서구", "광주 남구", "광주 북구", "광주 광산구");
        assertThat(Region.of("12300").sido()).isEqualTo(new Sido("12", "전남광주통합특별시"));
        assertThat(Region.of("12300")).isEqualTo(catalog.sigungu("12300")).hasSameHashCodeAs(catalog.sigungu("12300"));
    }

    @Test
    void Region에는_public_static_상수가_없다_Spring이_쿼리_값과_같은_이름의_필드로_바꿔_버리기_때문이다() {
        assertThat(Arrays.stream(Region.class.getFields()).filter(field -> Modifier.isStatic(field.getModifiers())))
                .isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"BUK_GU", "99999", "1230051000", "12", "", " 12300"})
    void 없는_코드는_거절한다(String code) {
        assertThatThrownBy(() -> Region.of(code)).isInstanceOf(IllegalArgumentException.class);
        assertThat(catalog.sigungu(code)).isNull();
    }

    @Test
    void null은_어느_단계에서도_없는_코드다() {
        assertThatThrownBy(() -> Region.of(null)).isInstanceOf(IllegalArgumentException.class);
        assertThat(catalog.sido(null)).isNull();
        assertThat(catalog.sigungusOf(null)).isNull();
        assertThat(catalog.dongsOf(null)).isNull();
    }

    @Test
    void DB_변환은_코드_문자열을_주고받는다() {
        RegionConverter converter = new RegionConverter();

        assertThat(converter.convertToDatabaseColumn(Region.of("12300"))).isEqualTo("12300");
        assertThat(converter.convertToEntityAttribute("11680")).isEqualTo(Region.of("11680"));
        assertThat(converter.convertToDatabaseColumn(null)).isNull();
        assertThat(converter.convertToEntityAttribute(null)).isNull();
    }
}
