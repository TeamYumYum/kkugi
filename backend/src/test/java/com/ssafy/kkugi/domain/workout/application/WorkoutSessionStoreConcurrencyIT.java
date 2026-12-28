package com.ssafy.kkugi.domain.workout.application;

import static com.ssafy.kkugi.domain.workout.WorkoutRecordFixtures.END;
import static com.ssafy.kkugi.domain.workout.WorkoutRecordFixtures.START;
import static com.ssafy.kkugi.domain.workout.WorkoutRecordFixtures.weight;
import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.domain.workout.application.WorkoutSessionStoreResult.Status;
import com.ssafy.kkugi.domain.workout.model.ExerciseRecordType;
import com.ssafy.kkugi.domain.workout.model.ExerciseWeightType;
import com.ssafy.kkugi.domain.workout.model.WorkoutRecordData;
import com.ssafy.kkugi.domain.workout.model.WorkoutRecordSetStatus;
import com.ssafy.kkugi.domain.workout.model.WorkoutRecordValues;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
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

/**
 * 운동 기록을 동시에 저장해도 데드락 없이 회원별 순서대로 판정하는지 운영과 같은 MySQL 8.4에서 본다. H2에는 갭 잠금이 없어 이 경합이 재현되지 않는다.
 *
 * <p>서버는 저장을 다시 시도하지 않는다. 그래서 데드락이 한 번이라도 나면 저장이 예외로 끝나 테스트가 실패한다.
 *
 * <p>Docker가 필요하므로 기본 빌드에서 빼고 {@code ./gradlew mysqlTest}로 돌린다.
 */
@Tag("mysql")
@Testcontainers
@SpringBootTest
@TestPropertySource(
        properties = {"spring.flyway.enabled=true", "spring.jpa.hibernate.ddl-auto=none"})
class WorkoutSessionStoreConcurrencyIT {

    @Container @ServiceConnection
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4");

    private static final int CONCURRENCY = 32;
    private static final int ROUNDS = 5;

    @Autowired private WorkoutSessionService service;
    @Autowired private JdbcTemplate jdbc;

    private long exerciseId;

    @BeforeEach
    void prepare() {
        jdbc.update("delete from personal_record");
        jdbc.update("delete from workout_record_set");
        jdbc.update("delete from workout_record_exercise");
        jdbc.update("delete from workout_record");
        jdbc.update("delete from workout_session");
        jdbc.update("delete from workout_member_lock");
        exerciseId =
                jdbc.queryForObject(
                        "select min(id) from exercise where record_type = 'WEIGHT_REPS'",
                        Long.class);
    }

    @Test
    void 서로_다른_회원의_첫_운동을_동시에_저장해도_모두_성공한다() throws Exception {
        // 회원 ID가 이어진 회원들은 personal_record 유일 색인의 같은 빈 구간에 첫 기록을 넣는다
        for (int round = 0; round < ROUNDS; round++) {
            long firstMember = 1_000L + round * CONCURRENCY;
            var saves = new ArrayList<Callable<WorkoutSessionStoreResult>>();
            for (int i = 0; i < CONCURRENCY; i++) {
                long member = firstMember + i;
                saves.add(() -> service.store(member, UUID.randomUUID(), lifting("60")));
            }

            assertThat(runTogether(saves))
                    .extracting(WorkoutSessionStoreResult::status)
                    .containsOnly(Status.CREATED);
        }

        assertThat(count("select count(*) from workout_session"))
                .isEqualTo((long) ROUNDS * CONCURRENCY);
        assertThat(count("select count(*) from personal_record where kind = 'BASELINE'"))
                .isEqualTo((long) ROUNDS * CONCURRENCY);
    }

    @Test
    void 이웃한_UUID를_동시에_저장해도_모두_성공한다() throws Exception {
        for (int round = 0; round < ROUNDS; round++) {
            long base = 2_000L + round * CONCURRENCY;
            var saves = new ArrayList<Callable<WorkoutSessionStoreResult>>();
            for (int i = 0; i < CONCURRENCY; i++) {
                long member = base + i;
                var uuid = new UUID(0xffffffffffff4000L, 0xa000000000000000L + member);
                saves.add(() -> service.store(member, uuid, bodyweight()));
            }

            assertThat(runTogether(saves))
                    .extracting(WorkoutSessionStoreResult::status)
                    .containsOnly(Status.CREATED);
        }
    }

    @Test
    void 같은_회원이_같은_기록을_동시에_보내면_하나만_저장하고_나머지는_재전송으로_답한다() throws Exception {
        for (int round = 0; round < ROUNDS; round++) {
            long member = 3_000L + round;
            var uuid = UUID.randomUUID();
            Callable<WorkoutSessionStoreResult> save =
                    () -> service.store(member, uuid, lifting("60"));

            var results = runTogether(List.of(save, save, save, save));

            assertThat(results)
                    .extracting(WorkoutSessionStoreResult::status)
                    .containsExactlyInAnyOrder(
                            Status.CREATED, Status.REPLAY, Status.REPLAY, Status.REPLAY);
            assertThat(results.stream().map(WorkoutSessionStoreResult::sessionId).distinct())
                    .hasSize(1);
            assertThat(count("select count(*) from workout_session where member_id = " + member))
                    .isEqualTo(1);
            // 잠금 행이 없던 회원의 첫 저장이 겹쳤다. 하나만 만들고 나머지는 그 행을 쓴다
            assertThat(
                            count(
                                    "select count(*) from workout_member_lock where member_id = "
                                            + member))
                    .isEqualTo(1);
        }
    }

    @Test
    void 같은_회원이_다른_무게를_동시에_보내면_기준선은_하나만_남는다() throws Exception {
        for (int round = 0; round < ROUNDS * 4; round++) {
            long member = 4_000L + round;

            var results =
                    runTogether(
                            List.<Callable<WorkoutSessionStoreResult>>of(
                                    () -> service.store(member, UUID.randomUUID(), lifting("60")),
                                    () -> service.store(member, UUID.randomUUID(), lifting("65"))));

            assertThat(results)
                    .extracting(WorkoutSessionStoreResult::status)
                    .containsOnly(Status.CREATED);
            var kinds =
                    jdbc.queryForList(
                            "select concat(kind, ' ', truncate(weight_kg, 0)) from personal_record"
                                    + " where member_id = ? order by id",
                            String.class,
                            member);
            // 60kg이 먼저면 65kg은 PR이고, 65kg이 먼저면 60kg은 아무것도 남기지 않는다
            assertThat(kinds).isIn(List.of("BASELINE 60", "RECORD 65"), List.of("BASELINE 65"));
        }
    }

    private <T> List<T> runTogether(List<Callable<T>> tasks) throws Exception {
        var start = new CyclicBarrier(tasks.size());
        try (var executor = Executors.newFixedThreadPool(tasks.size())) {
            var futures = new ArrayList<Future<T>>();
            for (var task : tasks) {
                futures.add(
                        executor.submit(
                                () -> {
                                    start.await(20, TimeUnit.SECONDS);
                                    return task.call();
                                }));
            }
            var results = new ArrayList<T>();
            for (var future : futures) {
                results.add(future.get(60, TimeUnit.SECONDS));
            }
            return results;
        }
    }

    private WorkoutRecordData lifting(String weightKg) {
        return performed(
                ExerciseRecordType.WEIGHT_REPS, ExerciseWeightType.EXTERNAL, weight(weightKg, 8));
    }

    /** 무게가 없어 개인 기록을 만들지 않는다. 세션 UUID 색인의 경합만 본다. */
    private WorkoutRecordData bodyweight() {
        return performed(
                ExerciseRecordType.REPS,
                ExerciseWeightType.NONE,
                new WorkoutRecordValues(null, 10, null));
    }

    private WorkoutRecordData performed(
            ExerciseRecordType recordType,
            ExerciseWeightType weightType,
            WorkoutRecordValues values) {
        var set =
                new WorkoutRecordData.SetData(
                        1, null, values, values, WorkoutRecordSetStatus.COMPLETED, END);
        var exercise =
                new WorkoutRecordData.ExerciseData(
                        1, null, exerciseId, "운동", recordType, weightType, 90, false, List.of(set));
        return new WorkoutRecordData(
                null, null, null, null, START, END, List.of(), List.of(exercise));
    }

    private long count(String sql) {
        return jdbc.queryForObject(sql, Long.class);
    }
}
