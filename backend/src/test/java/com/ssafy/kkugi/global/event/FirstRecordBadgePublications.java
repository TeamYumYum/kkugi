package com.ssafy.kkugi.global.event;

import java.util.List;
import java.util.Objects;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

/** 테스트가 만든 첫 기록 알림의 발행 기록만 찾는다. */
public final class FirstRecordBadgePublications {

    private static final String HANDLER = "member.first-record-badge-notification";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private FirstRecordBadgePublications() {}

    public static List<Long> idsOf(JdbcTemplate jdbc, long memberId) {
        return jdbc
                .query(
                        "select id, payload from event_publication where handler_id = ? order by id",
                        (row, index) ->
                                JSON.readTree(row.getString("payload")).path("memberId").asLong()
                                                == memberId
                                        ? row.getLong("id")
                                        : null,
                        HANDLER)
                .stream()
                .filter(Objects::nonNull)
                .toList();
    }

    public static void deleteFor(JdbcTemplate jdbc, long memberId) {
        for (Long id : idsOf(jdbc, memberId)) {
            jdbc.update("delete from event_publication where id = ?", id);
        }
    }
}
