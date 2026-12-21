package com.example.own.global.paging;

import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * id로 넘기는 커서. 값은 {"id":120}을 Base64URL(패딩 없음)로 만든 문자열이다 (계약 예시 "eyJpZCI6MTIwfQ").
 * 앱은 이 값을 해석하지 않고 받은 그대로 다시 보낸다.
 */
public final class IdCursor {

    /** 쿼리 size의 기본값과 최대값 (contracts/api/00-common.md 공통 값). 범위를 벗어나면 400 (2026-12-21 결정) */
    public static final int DEFAULT_SIZE = 20;
    public static final int MAX_SIZE = 50;

    private static final Pattern JSON = Pattern.compile("\\{\"id\":([1-9][0-9]{0,17})}");

    private IdCursor() {
    }

    public static String encode(long id) {
        String json = "{\"id\":" + id + "}";
        return Base64.getUrlEncoder().withoutPadding().encodeToString(json.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * @param cursor 앱이 보낸 커서. null이면 처음부터
     * @return 이 id보다 앞(더 작은 id)부터 읽는다. 처음부터면 null
     * @throws BusinessException INVALID_REQUEST: 서버가 만든 커서가 아닐 때
     */
    public static Long decode(String cursor) {
        if (cursor == null) {
            return null;
        }
        try {
            String json = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
            Matcher matcher = JSON.matcher(json);
            if (matcher.matches()) {
                return Long.parseLong(matcher.group(1));
            }
        } catch (IllegalArgumentException e) {
            // Base64가 아니거나 숫자가 너무 크다. 아래에서 400
        }
        throw new BusinessException(ErrorCode.INVALID_REQUEST);
    }
}
