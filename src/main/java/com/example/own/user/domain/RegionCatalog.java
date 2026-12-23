package com.example.own.user.domain;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 전국 행정구역 목록: 시·도 16개 → 시·군·구 256개 → 읍·면·동 3,559개 (PRD BR-17, contracts/api/02-profile.md).
 * 행정안전부 행정동 경계 2026-10-01 기준이다. 원본은 {@value #RESOURCE}다.
 * 순서는 원본 데이터 순서다(2026년 이전 행정 코드 순서라 새 코드의 오름차순과 다르다): 시·도는 처음 나온 순서,
 * 시·군·구는 그 시·도 안에서 처음 나온 순서, 읍·면·동은 그 시·군·구 안에서 나온 순서다.
 * 행정구역이 바뀌면 파일만 바꾼다. 모집글·활동 지역은 시·군·구 코드로 저장하므로, 시·군·구 코드가 바뀌면 DB 변경 SQL도 만든다.
 *
 * <p>목록은 {@link Region} 클래스가 처음 쓰일 때 한 번 읽는다({@link #get()}). 파일이 깨졌으면 그때 바로 실패한다.
 * 2026년 광주·전남 통합으로 시·도 코드 12(전남광주통합특별시)가 생겨 시·도는 16개다.
 */
public final class RegionCatalog {

    static final String RESOURCE = "regions/regions-20261001.tsv";

    /**
     * 시·군·구 앞에 붙이는 시·도 줄임말 (GET /v1/regions의 name, 예: 서울 강남구).
     * 통합특별시(12)는 사람들이 아는 대로 옛 광주 5개 구는 '광주', 나머지는 '전남'으로 쓴다.
     */
    private static final Map<String, String> SIDO_SHORT_NAMES = Map.ofEntries(
            Map.entry("11", "서울"), Map.entry("26", "부산"), Map.entry("27", "대구"), Map.entry("28", "인천"),
            Map.entry("12", "전남"), Map.entry("30", "대전"), Map.entry("31", "울산"), Map.entry("36", "세종"),
            Map.entry("41", "경기"), Map.entry("51", "강원"), Map.entry("43", "충북"), Map.entry("44", "충남"),
            Map.entry("47", "경북"), Map.entry("48", "경남"), Map.entry("50", "제주"), Map.entry("52", "전북"));

    /** 통합특별시 안의 옛 광주광역시 5개 구 */
    private static final Set<String> GWANGJU_SIGUNGU_CODES = Set.of("12210", "12240", "12270", "12300", "12330");

    private final List<Sido> sidos;
    private final Map<String, Sido> sidoByCode;
    private final List<Region> sigungus;
    private final Map<String, Region> sigunguByCode;
    private final Map<String, List<Region>> sigungusBySido;
    private final Map<String, List<Dong>> dongsBySigungu;

    private RegionCatalog(List<Sido> sidos, List<Region> sigungus, Map<String, List<Region>> sigungusBySido,
                          Map<String, List<Dong>> dongsBySigungu) {
        this.sidos = List.copyOf(sidos);
        this.sigungus = List.copyOf(sigungus);
        Map<String, Sido> sidoMap = new LinkedHashMap<>();
        sidos.forEach(sido -> sidoMap.put(sido.code(), sido));
        this.sidoByCode = Map.copyOf(sidoMap);
        Map<String, Region> sigunguMap = new LinkedHashMap<>();
        sigungus.forEach(region -> sigunguMap.put(region.code(), region));
        this.sigunguByCode = Map.copyOf(sigunguMap);
        this.sigungusBySido = copyOfLists(sigungusBySido);
        this.dongsBySigungu = copyOfLists(dongsBySigungu);
    }

    /** 전국 목록. */
    public static RegionCatalog get() {
        return Region.CATALOG;
    }

    public List<Sido> sidos() {
        return sidos;
    }

    /** 없으면 null */
    public Sido sido(String code) {
        return code == null ? null : sidoByCode.get(code);
    }

    /** 전국 시·군·구. 시·도 순서대로, 그 안에서 시·군·구 순서대로 이어 붙였다 ({@link #sigungusOf}와 같은 순서). */
    public List<Region> sigungus() {
        return sigungus;
    }

    /** 없으면 null */
    public Region sigungu(String code) {
        return code == null ? null : sigunguByCode.get(code);
    }

    /** 그 시·도의 시·군·구. 없는 시·도 코드면 null */
    public List<Region> sigungusOf(String sidoCode) {
        return sidoCode == null ? null : sigungusBySido.get(sidoCode);
    }

    /** 그 시·군·구의 읍·면·동. 없는 시·군·구 코드면 null */
    public List<Dong> dongsOf(String sigunguCode) {
        return sigunguCode == null ? null : dongsBySigungu.get(sigunguCode);
    }

    /** {@link Region}이 처음 쓰일 때 한 번 부른다. 다른 곳에서 부르지 않는다. */
    static RegionCatalog load() {
        List<String[]> rows = readRows();

        // 1차: 시·도와 시·군·구별 이름을 모은다. 세종처럼 시·군·구가 하나뿐인 시·도를 알아야 이름을 정할 수 있다.
        Map<String, Sido> sidos = new LinkedHashMap<>();
        Map<String, String[]> sigunguRows = new LinkedHashMap<>();
        Map<String, List<Dong>> dongs = new LinkedHashMap<>();
        Map<String, Integer> sigunguCountBySido = new LinkedHashMap<>();
        for (String[] row : rows) {
            String sidoCode = row[0];
            String sigunguCode = row[2];
            sidos.putIfAbsent(sidoCode, new Sido(sidoCode, row[1]));
            if (sigunguRows.putIfAbsent(sigunguCode, row) == null) {
                sigunguCountBySido.merge(sidoCode, 1, Integer::sum);
            }
            dongs.computeIfAbsent(sigunguCode, key -> new ArrayList<>()).add(new Dong(row[4], row[5], sigunguCode));
        }

        // 2차: 시·군·구를 만들어 시·도별로 묶는다
        Map<String, List<Region>> sigungusBySido = new LinkedHashMap<>();
        for (String[] row : sigunguRows.values()) {
            Sido sido = sidos.get(row[0]);
            Region region = new Region(row[2], row[3], sido,
                    displayName(sido, row[2], row[3], sigunguCountBySido.get(row[0])));
            sigungusBySido.computeIfAbsent(sido.code(), key -> new ArrayList<>()).add(region);
        }
        // 전국 목록은 시·도 순서대로 이어 붙인다. 파일 줄을 그대로 따르면 안 된다: 원본이 2026년 이전 코드 순서라서
        // 통합특별시의 전남 시·군, 대구로 옮긴 군위군, 새로 생긴 부천시의 구 같은 줄이 다른 시·도 사이에 끼어 있다.
        List<Region> sigungus = new ArrayList<>();
        for (Sido sido : sidos.values()) {
            sigungus.addAll(sigungusBySido.get(sido.code()));
        }
        return new RegionCatalog(new ArrayList<>(sidos.values()), sigungus, sigungusBySido, dongs);
    }

    private static String displayName(Sido sido, String sigunguCode, String sigunguName, int sigunguCountInSido) {
        String shortName = SIDO_SHORT_NAMES.get(sido.code());
        if (shortName == null) {
            throw new IllegalStateException("시·도 줄임말이 없다: " + sido.code() + " " + sido.name());
        }
        if (GWANGJU_SIGUNGU_CODES.contains(sigunguCode)) {
            shortName = "광주";
        }
        // 세종: 시·도와 시·군·구가 사실상 같아서 '세종 세종시' 대신 '세종'만 쓴다
        return sigunguCountInSido == 1 ? shortName : shortName + " " + sigunguName;
    }

    /** 주석(#)과 빈 줄을 빼고 읽는다. 칸 수와 코드 형식이 틀리면 줄 번호와 함께 실패한다. */
    private static List<String[]> readRows() {
        InputStream in = RegionCatalog.class.getClassLoader().getResourceAsStream(RESOURCE);
        if (in == null) {
            throw new IllegalStateException("지역 데이터 파일이 없다: " + RESOURCE);
        }
        List<String[]> rows = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            int lineNumber = 0;
            while ((line = reader.readLine()) != null) {
                lineNumber++;
                if (line.isBlank() || line.startsWith("#")) {
                    continue;
                }
                String[] row = line.split("\t", -1);
                if (row.length != 6 || !row[0].matches("\\d{2}") || !row[2].matches("\\d{5}")
                        || !row[4].matches("\\d{10}") || !row[2].startsWith(row[0]) || !row[4].startsWith(row[2])
                        || row[1].isBlank() || row[3].isBlank() || row[5].isBlank()) {
                    throw new IllegalStateException(RESOURCE + " " + lineNumber + "번째 줄 형식이 틀렸다");
                }
                rows.add(row);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return rows;
    }

    private static <T> Map<String, List<T>> copyOfLists(Map<String, List<T>> source) {
        Map<String, List<T>> copy = new LinkedHashMap<>();
        source.forEach((key, list) -> copy.put(key, List.copyOf(list)));
        return Map.copyOf(copy);
    }
}
