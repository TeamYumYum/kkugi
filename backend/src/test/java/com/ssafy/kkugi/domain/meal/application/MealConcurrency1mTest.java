package com.ssafy.kkugi.domain.meal.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.domain.meal.application.MealConcurrencyScenarioRunner.RunReport;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * 식사 동시 수정·삭제 불변조건을 MySQL에서 기본 100만 번 확인한다. 기본 {@code ./gradlew test}와 {@code ./gradlew
 * mysqlTest}에서는 돌지 않는다.
 *
 * <p>시나리오마다 회원과 식사를 나누고, 시나리오 안의 두 기기 경합은 그대로 두며 여러 일꾼이 동시에 돌린다. 식사 쓰기는 실제 서비스와 InnoDB 트랜잭션을 타고, 같은
 * 트랜잭션에 발행 기록도 남긴다. 뱃지 지급 같은 커밋 뒤 핸들러는 이 불변조건의 대상이 아니므로 전달만 끈다({@code
 * kkugi.event.publication.dispatch-enabled=false}). 쌓인 발행 기록과 뱃지 행은 주기적으로 지운다.
 *
 * <p>진행 로그와 요약은 {@code build/reports/meal-concurrency-1m.log}에 쓴다. 횟수는 {@code
 * -Dkkugi.meal.concurrency.scenarios=20000}으로 줄일 수 있다.
 *
 * <p>실행 전에 {@code infra/.env}를 팀 문서대로 채우고 MySQL·Redis를 띄운다. {@code infra/.env}는 이 테스트가 만들지 않는다.
 *
 * <pre>
 * cp infra/.env.example infra/.env   # 값을 채운다
 * docker compose -f infra/docker-compose.yml --env-file infra/.env up -d mysql redis
 * cd backend
 * ./gradlew mealConcurrency1mTest
 * </pre>
 *
 * <p>Windows에서는 저장소 루트에서 같은 compose 명령을 실행한 뒤 {@code backend\gradlew.bat mealConcurrency1mTest}를
 * 실행한다. 접속 정보는 {@code infra/.env}의 {@code DB_*}·{@code REDIS_*}를 쓴다.
 */
@Tag("mealConcurrency1m")
@SpringBootTest
@Import(MealConcurrencyScenarioRunner.class)
class MealConcurrency1mTest {

    static final long MEMBER = 979_209L;
    static final long SEED = MealConcurrencyScenarioRunner.DEFAULT_SEED;
    static final Path LOG_FILE = Path.of("build", "reports", "meal-concurrency-1m.log");

    @Autowired private MealConcurrencyScenarioRunner runner;
    @Autowired private JdbcTemplate jdbc;

    @DynamicPropertySource
    static void mysqlFromInfraEnv(DynamicPropertyRegistry registry) {
        Map<String, String> env = loadInfraEnv();
        String host = first(env, "DB_HOST", "localhost");
        String port = first(env, "DB_PORT", "3306");
        String name = first(env, "DB_NAME", "nyamnyam");
        String username = required(env, "DB_USERNAME");
        String password = required(env, "DB_PASSWORD");
        int workers = workers();
        registry.add(
                "spring.datasource.url",
                () ->
                        "jdbc:mysql://%s:%s/%s?serverTimezone=Asia/Seoul&characterEncoding=UTF-8"
                                .formatted(host, port, name));
        registry.add("spring.datasource.username", () -> username);
        registry.add("spring.datasource.password", () -> password);
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "none");
        registry.add(
                "spring.datasource.hikari.maximum-pool-size",
                () -> Integer.toString(Math.min(40, workers + 8)));
        registry.add("spring.datasource.hikari.minimum-idle", () -> "8");
        registry.add("kkugi.event.publication.dispatch-enabled", () -> "false");
        registry.add("spring.jpa.show-sql", () -> "false");
        registry.add("logging.level.root", () -> "WARN");
        registry.add("logging.level.org.hibernate.SQL", () -> "WARN");
        registry.add("logging.level.org.hibernate.orm.jdbc.bind", () -> "WARN");
        registry.add("spring.data.redis.host", () -> first(env, "REDIS_HOST", "localhost"));
        registry.add("spring.data.redis.port", () -> first(env, "REDIS_PORT", "6379"));
        registry.add("spring.data.redis.password", () -> first(env, "REDIS_PASSWORD", ""));
        registry.add("management.health.redis.enabled", () -> "true");
    }

    @AfterEach
    void cleanUp() {
        int scenarios = scenarios();
        jdbc.update(
                "delete from meal_item where meal_id in (select id from meal"
                        + " where member_id >= ? and member_id < ?)",
                MEMBER,
                MEMBER + scenarios);
        jdbc.update(
                "delete from meal where member_id >= ? and member_id < ?",
                MEMBER,
                MEMBER + scenarios);
        jdbc.update(
                "delete from meal_idempotency_key where member_id >= ? and member_id < ?",
                MEMBER,
                MEMBER + scenarios);
        jdbc.update("delete from event_publication");
        jdbc.update(
                "delete from member_badge where member_id >= ? and member_id < ?",
                MEMBER,
                MEMBER + scenarios);
    }

    @Test
    void 두_기기의_수정_삭제_재시도를_백만_번_돌려_불변조건을_지킨다() {
        int scenarios = scenarios();
        int workers = workers();
        long seed = seed();
        RunReport report = runner.runParallel(MEMBER, scenarios, seed, workers, logFile());
        assertThat(report.violations())
                .as(MealConcurrencyScenarioRunner.summaryLine(report))
                .isZero();
    }

    static int scenarios() {
        return integerProperty("kkugi.meal.concurrency.scenarios", 1_000_000);
    }

    static int workers() {
        String raw = System.getProperty("kkugi.meal.concurrency.workers", "");
        if (raw != null && !raw.isBlank()) {
            return Math.max(1, Integer.parseInt(raw));
        }
        return MealConcurrencyScenarioRunner.defaultWorkers();
    }

    static long seed() {
        return Long.getLong("kkugi.meal.concurrency.seed", SEED);
    }

    static Path logFile() {
        String raw = System.getProperty("kkugi.meal.concurrency.log", "");
        Path path = raw == null || raw.isBlank() ? LOG_FILE : Path.of(raw);
        return path.toAbsolutePath().normalize();
    }

    private static int integerProperty(String name, int fallback) {
        String raw = System.getProperty(name);
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        return Integer.parseInt(raw);
    }

    private static Map<String, String> loadInfraEnv() {
        Map<String, String> values = new LinkedHashMap<>();
        Path envFile = Path.of("..", "infra", ".env");
        if (!Files.isRegularFile(envFile)) {
            throw new IllegalStateException(
                    "infra/.env가 없다. infra/.env.example을 복사해 값을 채우고 MySQL·Redis를 띄운 뒤 ./gradlew mealConcurrency1mTest를 실행한다.");
        }
        try {
            for (String line : Files.readAllLines(envFile)) {
                String trimmed = line.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("#") || !trimmed.contains("=")) {
                    continue;
                }
                int eq = trimmed.indexOf('=');
                values.put(trimmed.substring(0, eq).trim(), trimmed.substring(eq + 1).trim());
            }
        } catch (IOException e) {
            throw new IllegalStateException("infra/.env를 읽지 못했다", e);
        }
        return values;
    }

    private static String first(Map<String, String> env, String key, String fallback) {
        String system = System.getenv(key);
        if (system != null && !system.isBlank()) {
            return system;
        }
        String file = env.get(key);
        return file == null || file.isBlank() ? fallback : file;
    }

    private static String required(Map<String, String> env, String key) {
        String value = first(env, key, "");
        if (value.isBlank()) {
            throw new IllegalStateException(
                    "infra/.env에 " + key + "가 없다. 값을 채운 뒤 MySQL·Redis를 띄우고 다시 실행한다.");
        }
        return value;
    }
}
