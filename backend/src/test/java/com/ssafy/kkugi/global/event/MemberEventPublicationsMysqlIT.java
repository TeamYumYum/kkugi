package com.ssafy.kkugi.global.event;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

/** 탈퇴 회원의 발행 기록 삭제와 ADR-0035의 배포 뒤 SQL을 MySQL 8.4에서 확인한다. */
@Tag("mysql")
@Testcontainers
@SpringBootTest
@TestPropertySource(
        properties = {"spring.flyway.enabled=true", "spring.jpa.hibernate.ddl-auto=none"})
class MemberEventPublicationsMysqlIT {

    @Container @ServiceConnection
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4");

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 29, 12, 0);
    private static final String LEFT_BEHIND =
            " FROM event_publication p"
                    + " JOIN member m ON m.id = CAST(p.payload ->> '$.memberId' AS UNSIGNED)"
                    + " WHERE m.status = 'DEACTIVATED'"
                    + " AND p.processed_at IS NULL AND p.next_attempt_at IS NULL";

    @Autowired private MemberEventPublications publications;
    @Autowired private EventPublicationRepository repository;
    @Autowired private JdbcTemplate jdbc;

    @Test
    void 탈퇴_회원의_줄만_지운다() {
        EventPublication processed = row(81);
        processed.markProcessed(NOW);
        repository.save(processed);
        EventPublication other = row(82);
        other.markProcessed(NOW);
        repository.save(other);

        assertThat(publications.erase(List.of(81L))).isEqualTo(1);
        assertThat(repository.findAll())
                .extracting(EventPublication::getId)
                .containsExactly(other.getId());

        repository.deleteAllInBatch();
        member(83, "DEACTIVATED");
        member(84, "ACTIVE");
        for (long memberId : new long[] {83, 84}) {
            EventPublication stopped = row(memberId);
            stopped.stop();
            repository.save(stopped);
        }
        EventPublication pending = repository.save(row(83));

        assertThat(jdbc.queryForObject("SELECT COUNT(*)" + LEFT_BEHIND, Integer.class))
                .isEqualTo(1);
        assertThat(jdbc.update("DELETE p" + LEFT_BEHIND)).isEqualTo(1);
        assertThat(repository.findAll())
                .hasSize(2)
                .extracting(EventPublication::getId)
                .contains(pending.getId());
    }

    private void member(long id, String status) {
        jdbc.update(
                "insert into member (id, status, role, created_at, updated_at)"
                        + " values (?, ?, 'USER', now(), now())",
                id,
                status);
    }

    private static EventPublication row(long memberId) {
        return EventPublication.record(
                "test.Event", "test.handler", "{\"memberId\":" + memberId + "}", NOW);
    }
}
