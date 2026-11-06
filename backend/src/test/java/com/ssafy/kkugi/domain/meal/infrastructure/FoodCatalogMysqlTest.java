package com.ssafy.kkugi.domain.meal.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.util.List;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;

/** Only an explicitly named, isolated local MySQL schema may run this destructive experiment. */
@EnabledIfEnvironmentVariable(
        named = "FOOD_CATALOG_MYSQL_URL",
        matches = "jdbc:mysql://127\\.0\\.0\\.1:13346/food_catalog_246\\?.*")
class FoodCatalogMysqlTest {

    private static final Path MIGRATIONS = Path.of("src/main/resources/db/migration");
    private static final String SEED = "R__meal_food_seed.sql";

    @TempDir Path schema;
    @TempDir Path snapshot;

    private Flyway flyway() {
        return Flyway.configure()
                .dataSource(System.getenv("FOOD_CATALOG_MYSQL_URL"), "root", "")
                .locations("filesystem:" + schema, "filesystem:" + snapshot)
                .outOfOrder(true)
                .load();
    }

    /** The committed seed is replaced by the experiment's own copy so Flyway sees one food seed. */
    private void copyMigrationsWithoutSeed() throws Exception {
        try (var files = Files.list(MIGRATIONS)) {
            for (Path file : files.filter(f -> !f.getFileName().toString().equals(SEED)).toList()) {
                Files.copy(file, schema.resolve(file.getFileName()));
            }
        }
    }

    @Test
    void committed_seed_is_the_default_snapshot() {
        assertThat(MIGRATIONS.resolve(SEED)).isRegularFile();
    }

    @Test
    void snapshot_reapply_disappearance_and_failure_preserve_ids_and_meal_references()
            throws Exception {
        copyMigrationsWithoutSeed();
        String sql =
                System.getenv()
                        .getOrDefault("FOOD_CATALOG_SQL", MIGRATIONS.resolve(SEED).toString());
        String original = Files.readString(Path.of(sql));
        String next = Files.readString(Path.of(System.getenv("FOOD_CATALOG_NEXT_SQL")));
        Path repeatable = snapshot.resolve(SEED);
        Files.writeString(repeatable, original);
        flyway().migrate();
        try (Connection connection =
                DriverManager.getConnection(System.getenv("FOOD_CATALOG_MYSQL_URL"), "root", "")) {
            for (String keyword : List.of("닭가슴살", "목살", "달걀", "쌀밥")) {
                String source = List.of("달걀", "쌀밥").contains(keyword) ? "MFDS_FOOD" : "RDA_FCT";
                assertThat(
                                scalar(
                                        connection,
                                        "SELECT COUNT(*) FROM food WHERE is_active=1 AND name LIKE '%"
                                                + keyword
                                                + "%' AND catalog_source='"
                                                + source
                                                + "'"
                                                + " AND kcal_per_100g IS NOT NULL"
                                                + " AND carbohydrate_g_per_100g IS NOT NULL"
                                                + " AND protein_g_per_100g IS NOT NULL"
                                                + " AND fat_g_per_100g IS NOT NULL"
                                                + " AND kcal_per_100g>=0 AND carbohydrate_g_per_100g>=0"
                                                + " AND protein_g_per_100g>=0 AND fat_g_per_100g>=0"))
                        .as("검색어 %s의 영양이 있는 음식", keyword)
                        .isPositive();
            }
            for (List<String> expected :
                    List.of(
                            List.of("닭가슴살", "I008000D029g"),
                            List.of("닭가슴살", "I008000D029b"),
                            List.of("목살", "I014000D139g"))) {
                assertThat(
                                scalar(
                                        connection,
                                        "SELECT COUNT(*) FROM food WHERE is_active=1 AND catalog_source='RDA_FCT'"
                                                + " AND source_id='"
                                                + expected.get(1)
                                                + "' AND name LIKE '%"
                                                + expected.get(0)
                                                + "%'"))
                        .as("새 국가표준 식품코드 %s의 검색", expected.get(1))
                        .isEqualTo(1);
            }
            long mfdsCount =
                    scalar(
                            connection,
                            "SELECT COUNT(*) FROM food WHERE catalog_source='MFDS_FOOD' AND is_active=1");
            long fctCount =
                    scalar(
                            connection,
                            "SELECT COUNT(*) FROM food WHERE catalog_source='RDA_FCT' AND is_active=1");
            assertThat(mfdsCount).isEqualTo(2554);
            assertThat(fctCount).isEqualTo(1906);
            long initialCount = scalar(connection, "SELECT COUNT(*) FROM food WHERE is_active=1");
            assertThat(initialCount).isGreaterThan(0);
            long id =
                    scalar(
                            connection,
                            "SELECT id FROM food WHERE name='김밥' AND brand_name IS NULL AND is_active=1");
            execute(
                    connection,
                    "INSERT INTO meal (client_uuid,member_id,eaten_at,meal_type,version,created_at,updated_at) VALUES ('"
                            + UUID.randomUUID()
                            + "',1,NOW(6),'LUNCH',0,NOW(6),NOW(6))");
            long mealId = scalar(connection, "SELECT LAST_INSERT_ID()");
            execute(
                    connection,
                    "INSERT INTO meal_item (meal_id,item_order,food_id,food_name,grams,kcal_per_100g,carbohydrate_g_per_100g,protein_g_per_100g,fat_g_per_100g) SELECT "
                            + mealId
                            + ",0,id,name,100,kcal_per_100g,carbohydrate_g_per_100g,protein_g_per_100g,fat_g_per_100g FROM food WHERE id="
                            + id);

            Files.writeString(repeatable, original + "\n-- force repeatable validation\n");
            flyway().migrate();
            assertThat(
                            scalar(
                                    connection,
                                    "SELECT id FROM food WHERE name='김밥' AND brand_name IS NULL AND is_active=1"))
                    .isEqualTo(id);
            assertThat(scalar(connection, "SELECT COUNT(*) FROM food WHERE is_active=1"))
                    .isEqualTo(initialCount);

            Files.writeString(repeatable, next);
            flyway().migrate();
            assertThat(scalar(connection, "SELECT is_active FROM food WHERE id=" + id)).isZero();
            assertThat(scalar(connection, "SELECT food_id FROM meal_item WHERE meal_id=" + mealId))
                    .isEqualTo(id);
            assertThat(scalar(connection, "SELECT COUNT(*) FROM food WHERE is_active=1"))
                    .isEqualTo(initialCount - 1);
            assertThat(
                            scalar(
                                    connection,
                                    "SELECT COUNT(*) FROM food WHERE catalog_source='RDA_FCT' AND is_active=1"))
                    .isEqualTo(fctCount);

            long fctId = scalar(connection, "SELECT id FROM food WHERE source_id='I008000D029g'");
            String fctRemoved =
                    original.replaceAll(
                            "(?m)^\\(CONVERT\\(X'"
                                    + java.util.HexFormat.of()
                                            .formatHex(
                                                    "I008000D029g"
                                                            .getBytes(
                                                                    java.nio.charset
                                                                            .StandardCharsets
                                                                            .UTF_8))
                                    + "' USING utf8mb4\\),[^\\n]*\\),\\n",
                            "");
            assertThat(fctRemoved).isNotEqualTo(original);
            Files.writeString(repeatable, fctRemoved);
            flyway().migrate();
            assertThat(scalar(connection, "SELECT is_active FROM food WHERE id=" + fctId)).isZero();
            assertThat(
                            scalar(
                                    connection,
                                    "SELECT COUNT(*) FROM food WHERE catalog_source='MFDS_FOOD' AND is_active=1"))
                    .isEqualTo(mfdsCount);
            assertThat(
                            scalar(
                                    connection,
                                    "SELECT COUNT(*) FROM food WHERE catalog_source='RDA_FCT' AND is_active=1"))
                    .isEqualTo(fctCount - 1);

            Files.writeString(repeatable, original + "\n-- restore snapshot\n");
            flyway().migrate();
            long beforeFailure = scalar(connection, "SELECT SUM(is_active) FROM food");
            String broken =
                    original.replace(
                            "COMMIT;",
                            "UPDATE food SET is_active=0 WHERE id="
                                    + id
                                    + ";\n"
                                    + "UPDATE food SET kcal_per_100g=-1 WHERE id="
                                    + id
                                    + ";\nCOMMIT;");
            Files.writeString(repeatable, broken);
            assertThatThrownBy(() -> flyway().migrate()).isInstanceOf(FlywayException.class);
            assertThat(scalar(connection, "SELECT SUM(is_active) FROM food"))
                    .isEqualTo(beforeFailure);
            assertThat(scalar(connection, "SELECT COUNT(*) FROM food WHERE kcal_per_100g<0"))
                    .isZero();
            assertThat(scalar(connection, "SELECT food_id FROM meal_item WHERE meal_id=" + mealId))
                    .isEqualTo(id);
            Files.writeString(repeatable, original + "\n-- forward recovery\n");
            flyway().repair();
            flyway().migrate();
            assertThat(scalar(connection, "SELECT SUM(is_active) FROM food"))
                    .isEqualTo(initialCount);
        }
    }

    private static void execute(Connection connection, String sql) throws Exception {
        try (var statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    private static long scalar(Connection connection, String sql) throws Exception {
        try (var statement = connection.createStatement();
                var result = statement.executeQuery(sql)) {
            assertThat(result.next()).isTrue();
            return result.getLong(1);
        }
    }
}
