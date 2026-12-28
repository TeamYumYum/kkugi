package com.ssafy.kkugi.global.event;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import tools.jackson.databind.json.JsonMapper;

/** 온보딩을 커밋하는 테스트가 남긴 Growth 시작의 발행 기록만 찾고 지운다(S15P31E101-816). */
public final class GrowthStartPublications {

    public static final String HANDLER = "growth.start-on-member-onboarded";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private GrowthStartPublications() {}

    /** 그 회원의 발행 기록마다 처리된 시각을 돌려준다. 처리되지 않았으면 null이다. */
    public static List<LocalDateTime> processedAtsOf(JdbcTemplate jdbc, long memberId) {
        return rowsOf(jdbc, memberId).stream().map(Row::processedAt).toList();
    }

    /** 남은 전달이 지운 뒤에 다시 돌지 않게 실행기가 빌 때까지 기다린 뒤 지운다. */
    public static void deleteAfterIdle(
            JdbcTemplate jdbc, ThreadPoolTaskExecutor eventExecutor, long memberId) {
        EventExecutorIdle.waitFor(eventExecutor);
        for (Row row : rowsOf(jdbc, memberId)) {
            jdbc.update("delete from event_publication where id = ?", row.id());
        }
    }

    private static List<Row> rowsOf(JdbcTemplate jdbc, long memberId) {
        return jdbc
                .query(
                        "select id, payload, processed_at from event_publication"
                                + " where handler_id = ? order by id",
                        (row, index) ->
                                JSON.readTree(row.getString("payload")).path("memberId").asLong()
                                                == memberId
                                        ? new Row(
                                                row.getLong("id"),
                                                row.getObject("processed_at", LocalDateTime.class))
                                        : null,
                        HANDLER)
                .stream()
                .filter(Objects::nonNull)
                .toList();
    }

    private record Row(long id, LocalDateTime processedAt) {}
}
