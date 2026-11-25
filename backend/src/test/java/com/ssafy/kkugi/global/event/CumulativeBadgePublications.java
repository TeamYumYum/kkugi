package com.ssafy.kkugi.global.event;

import java.util.List;
import java.util.Objects;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 테스트가 만든 누적 뱃지 알림의 발행 기록만 찾는다(S15P31E101-804). */
public final class CumulativeBadgePublications {

    private static final String HANDLER = "member.cumulative-badge-notification";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private CumulativeBadgePublications() {}

    /** 이 회원의 누적 뱃지 알림 발행 기록이다. {@code badgeId}가 null이면 모든 뱃지다. */
    public static List<Long> idsOf(JdbcTemplate jdbc, long memberId, Long badgeId) {
        return jdbc
                .query(
                        "select id, payload from event_publication where handler_id = ? order by id",
                        (row, index) -> {
                            JsonNode payload = JSON.readTree(row.getString("payload"));
                            boolean mine =
                                    payload.path("memberId").asLong() == memberId
                                            && (badgeId == null
                                                    || payload.path("badgeId").asLong() == badgeId);
                            return mine ? row.getLong("id") : null;
                        },
                        HANDLER)
                .stream()
                .filter(Objects::nonNull)
                .toList();
    }

    public static void deleteFor(JdbcTemplate jdbc, long memberId) {
        for (Long id : idsOf(jdbc, memberId, null)) {
            jdbc.update("delete from event_publication where id = ?", id);
        }
    }
}
