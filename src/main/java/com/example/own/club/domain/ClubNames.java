package com.example.own.club.domain;

import java.util.Locale;
import java.util.regex.Pattern;

/** 클럽 이름 규칙 (PRD v2 BR-34, contracts/api/09-club.md의 POST /v1/clubs). 만들기와 수정이 같이 쓴다. */
public final class ClubNames {

    public static final int MAX_LENGTH = 20;

    /** 한글, 영문, 숫자, 밑줄, 띄어쓰기로 2~20자. 한글의 범위는 닉네임(Nicknames)과 같다. */
    private static final Pattern PATTERN = Pattern.compile("[가-힣ㄱ-ㅎㅏ-ㅣa-zA-Z0-9_ ]{2," + MAX_LENGTH + "}");

    private ClubNames() {
    }

    /**
     * 저장할 이름. 앞뒤 띄어쓰기를 지운다. 탭이나 줄바꿈은 띄어쓰기가 아니라 쓸 수 없는 글자라서 지우지 않는다.
     * 정규식(" +$")으로 지우지 않는다. 띄어쓰기가 아주 많은 이름을 보내면 시간이 길이의 제곱으로 늘어 서버가 멈춘다.
     */
    public static String trim(String name) {
        int start = 0;
        int end = name.length();
        while (start < end && name.charAt(start) == ' ') {
            start++;
        }
        while (end > start && name.charAt(end - 1) == ' ') {
            end--;
        }
        return name.substring(start, end);
    }

    /** @param trimmed {@link #trim}을 거친 이름. 길이는 앞뒤 띄어쓰기를 지운 뒤에 센다 */
    public static boolean isValid(String trimmed) {
        return PATTERN.matcher(trimmed).matches();
    }

    /** 중복을 비교하는 값. 영문 대소문자나 띄어쓰기만 다르면 같은 이름으로 본다. */
    public static String key(String name) {
        return name.replace(" ", "").toLowerCase(Locale.ROOT);
    }
}
