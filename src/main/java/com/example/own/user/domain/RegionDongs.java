package com.example.own.user.domain;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * 광주 5개 구의 읍·면·동 목록 (GET /v1/regions/dong, contracts/api/02-profile.md).
 * code는 행정안전부 행정동 코드 10자리다. 2026-10-01 기준이다.
 * 2026년 광주·전남 통합으로 시·군·구 코드 5자리가 모두 바뀌었다 (예: 동구 29110 → 12210).
 * 앞 2자리만 바꿔서는 옛 코드와 맞출 수 없다. 동 이름과 개수(96개)는 그 전과 같다.
 * 북구의 중흥1동과 중흥동, 북구·광산구의 우산동은 원본 그대로다. 같은 이름이 있으니 화면에서는 code로 구분한다.
 * 행정동이 나뉘거나 합쳐지면 이 목록을 고친다. 모집글·활동 지역은 구(Region)까지만 저장하므로 DB는 바꾸지 않아도 된다.
 * 구마다 행정동 코드 순서로 둔다. 이 순서가 응답 순서다.
 */
public final class RegionDongs {

    /** 읍·면·동 하나. */
    public record Dong(String code, String name) {
    }

    private static final Map<Region, List<Dong>> DONGS = new EnumMap<>(Region.class);

    static {
        DONGS.put(Region.DONG_GU, List.of(
                new Dong("1221052500", "충장동"),
                new Dong("1221054500", "동명동"),
                new Dong("1221056000", "계림1동"),
                new Dong("1221057000", "계림2동"),
                new Dong("1221059000", "산수1동"),
                new Dong("1221060000", "산수2동"),
                new Dong("1221062000", "지산1동"),
                new Dong("1221063000", "지산2동"),
                new Dong("1221065500", "서남동"),
                new Dong("1221068500", "학동"),
                new Dong("1221071000", "학운동"),
                new Dong("1221073000", "지원1동"),
                new Dong("1221074000", "지원2동")));

        DONGS.put(Region.SEO_GU, List.of(
                new Dong("1224057500", "양동"),
                new Dong("1224059000", "양3동"),
                new Dong("1224065000", "농성1동"),
                new Dong("1224066000", "농성2동"),
                new Dong("1224073000", "광천동"),
                new Dong("1224074000", "유덕동"),
                new Dong("1224074500", "치평동"),
                new Dong("1224075100", "상무1동"),
                new Dong("1224075200", "상무2동"),
                new Dong("1224076000", "화정1동"),
                new Dong("1224077000", "화정2동"),
                new Dong("1224078000", "화정3동"),
                new Dong("1224079000", "화정4동"),
                new Dong("1224080000", "서창동"),
                new Dong("1224082100", "금호1동"),
                new Dong("1224082400", "금호2동"),
                new Dong("1224083000", "풍암동"),
                new Dong("1224084000", "동천동")));

        DONGS.put(Region.NAM_GU, List.of(
                new Dong("1227051000", "양림동"),
                new Dong("1227052000", "방림1동"),
                new Dong("1227053000", "방림2동"),
                new Dong("1227053700", "봉선1동"),
                new Dong("1227053800", "봉선2동"),
                new Dong("1227054500", "사직동"),
                new Dong("1227060500", "월산동"),
                new Dong("1227063000", "월산4동"),
                new Dong("1227064000", "월산5동"),
                new Dong("1227067000", "백운1동"),
                new Dong("1227068000", "백운2동"),
                new Dong("1227069000", "주월1동"),
                new Dong("1227070000", "주월2동"),
                new Dong("1227070500", "진월동"),
                new Dong("1227071000", "효덕동"),
                new Dong("1227072000", "송암동"),
                new Dong("1227073000", "대촌동")));

        DONGS.put(Region.BUK_GU, List.of(
                new Dong("1230051000", "중흥1동"),
                new Dong("1230053500", "중흥동"),
                new Dong("1230055500", "중앙동"),
                new Dong("1230057000", "임동"),
                new Dong("1230058000", "신안동"),
                new Dong("1230059000", "용봉동"),
                new Dong("1230060100", "운암1동"),
                new Dong("1230060200", "운암2동"),
                new Dong("1230060300", "운암3동"),
                new Dong("1230061500", "동림동"),
                new Dong("1230062000", "우산동"),
                new Dong("1230063500", "풍향동"),
                new Dong("1230065000", "문화동"),
                new Dong("1230065600", "문흥1동"),
                new Dong("1230065700", "문흥2동"),
                new Dong("1230066100", "두암1동"),
                new Dong("1230066200", "두암2동"),
                new Dong("1230066300", "두암3동"),
                new Dong("1230066600", "삼각동"),
                new Dong("1230066900", "일곡동"),
                new Dong("1230067300", "매곡동"),
                new Dong("1230067600", "오치1동"),
                new Dong("1230067700", "오치2동"),
                new Dong("1230068500", "석곡동"),
                new Dong("1230069500", "건국동"),
                new Dong("1230069600", "양산동"),
                new Dong("1230069700", "신용동")));

        DONGS.put(Region.GWANGSAN_GU, List.of(
                new Dong("1233051500", "송정1동"),
                new Dong("1233052500", "송정2동"),
                new Dong("1233054000", "도산동"),
                new Dong("1233055000", "신흥동"),
                new Dong("1233056500", "어룡동"),
                new Dong("1233058000", "우산동"),
                new Dong("1233060000", "월곡1동"),
                new Dong("1233061000", "월곡2동"),
                new Dong("1233062000", "비아동"),
                new Dong("1233062400", "첨단1동"),
                new Dong("1233062600", "첨단2동"),
                new Dong("1233063000", "신가동"),
                new Dong("1233063500", "운남동"),
                new Dong("1233063700", "수완동"),
                new Dong("1233064000", "하남동"),
                new Dong("1233065000", "임곡동"),
                new Dong("1233066000", "동곡동"),
                new Dong("1233067000", "평동"),
                new Dong("1233068000", "삼도동"),
                new Dong("1233069000", "본량동"),
                new Dong("1233070000", "신창동")));
    }

    private RegionDongs() {
    }

    /** 그 구의 읍·면·동 목록. 5개 구 모두 목록이 있다. */
    public static List<Dong> of(Region region) {
        return DONGS.get(region);
    }
}
