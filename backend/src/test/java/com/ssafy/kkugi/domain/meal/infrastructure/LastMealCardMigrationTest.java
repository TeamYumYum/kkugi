package com.ssafy.kkugi.domain.meal.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

/** 기존 행과 새 행의 기본값을 운영과 같은 MySQL에서 확인한다. */
@Tag("mysql")
@Testcontainers
class LastMealCardMigrationTest {
    @Container static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4");

    @Test
    void existingAndNewMealsDefaultToFalse() throws Exception {
        Flyway.configure()
                .dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())
                .target("202611161000")
                .load()
                .migrate();
        try (var connection = MYSQL.createConnection("");
                var statement = connection.createStatement()) {
            String insert =
                    "insert into meal (client_uuid, member_id, client_revision, eaten_at, meal_type,"
                            + " photo_candidate_count, version, created_at, updated_at)"
                            + " values ('%s', 1, 1, now(6), 'LUNCH', 0, 0, now(6), now(6))";
            statement.executeUpdate(insert.formatted("00000000-0000-0000-0000-000000000001"));
            Flyway.configure()
                    .dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())
                    .load()
                    .migrate();
            statement.executeUpdate(insert.formatted("00000000-0000-0000-0000-000000000002"));
            try (var rows =
                    statement.executeQuery("select from_last_meal_card from meal order by id")) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getBoolean(1)).isFalse();
                assertThat(rows.wasNull()).isFalse();
                assertThat(rows.next()).isTrue();
                assertThat(rows.getBoolean(1)).isFalse();
                assertThat(rows.wasNull()).isFalse();
                assertThat(rows.next()).isFalse();
            }
        }
    }
}
