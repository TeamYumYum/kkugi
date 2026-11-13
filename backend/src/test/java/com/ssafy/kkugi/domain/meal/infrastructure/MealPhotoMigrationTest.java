package com.ssafy.kkugi.domain.meal.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

/**
 * S15P31E101-661 T28. 사진 식사의 후보 수 CHECK를 0~18로 넓힌 마이그레이션을 운영과 같은 MySQL 8.4에 적용해 확인한다. 테스트 DB(H2)는
 * Flyway를 쓰지 않으므로 이 검사는 MySQL에서만 할 수 있다.
 *
 * <p>Docker가 필요하므로 기본 빌드에서 빼고 {@code ./gradlew mysqlTest}로 돌린다.
 */
@Tag("mysql")
@Testcontainers
class MealPhotoMigrationTest {

    @Container static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4");

    @Test
    void candidateCountCheckAllowsEighteen() throws SQLException {
        Flyway.configure()
                .dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())
                .load()
                .migrate();

        try (Connection connection = MYSQL.createConnection("");
                Statement statement = connection.createStatement()) {
            statement.executeUpdate(
                    "insert into meal_photo (format, size_bytes, content) values ('JPEG', 1, 'x')");
            statement.executeUpdate(
                    "insert into meal_photo_recognition (member_id, photo_id, status, failure_reason)"
                            + " values (1, last_insert_id(), 'FAILED', 'TIMEOUT')");
            long recognitionId = lastRecognitionId(statement);

            assertThat(insertMeal(statement, "a", recognitionId, 18)).isOne();
            assertThatThrownBy(() -> insertMeal(statement, "b", recognitionId, 19))
                    .hasMessageContaining("ck_meal_photo_candidate_count");
            assertThatThrownBy(() -> insertMeal(statement, "c", null, 1))
                    .hasMessageContaining("ck_meal_photo_candidate_count");
            assertThat(insertMeal(statement, "d", null, 0)).isOne();
        }
    }

    private static long lastRecognitionId(Statement statement) throws SQLException {
        try (var rows = statement.executeQuery("select max(id) from meal_photo_recognition")) {
            rows.next();
            return rows.getLong(1);
        }
    }

    private static int insertMeal(Statement statement, String uuid, Long recognitionId, int count)
            throws SQLException {
        return statement.executeUpdate(
                ("insert into meal (client_uuid, member_id, eaten_at, meal_type, photo_recognition_id,"
                                + " photo_candidate_count, version, created_at, updated_at)"
                                + " values ('00000000-0000-0000-0000-00000000000%s', 1, now(6), 'LUNCH', %s, %d, 0, now(6), now(6))")
                        .formatted(uuid, recognitionId, count));
    }
}
