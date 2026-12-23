package com.example.own.support;

import java.util.List;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;

/** 저장된 알림 설정을 JDBC로 만든다. 칸이 늘어도 테스트를 고치지 않게 칸 이름은 DB에서 읽는다. */
public final class NotificationSettingRows {

    private NotificationSettingRows() {
    }

    /** 모든 칸을 value로 저장한다. exceptions에 적은 칸(예: post_cancelled)만 반대다. */
    public static void insert(JdbcTemplate jdbc, long userId, boolean value, String... exceptions) {
        List<String> columns = jdbc.queryForList(
                "select lower(column_name) from information_schema.columns"
                        + " where lower(table_name) = 'notification_settings' and lower(column_name) <> 'user_id'",
                String.class);
        List<String> opposite = List.of(exceptions);
        if (!columns.containsAll(opposite)) {
            throw new IllegalArgumentException("없는 칸: " + opposite);
        }
        String values = columns.stream().map(column -> String.valueOf(value != opposite.contains(column)))
                .collect(Collectors.joining(", "));
        jdbc.update("insert into notification_settings (user_id, " + String.join(", ", columns) + ") values (?, "
                + values + ")", userId);
    }
}
